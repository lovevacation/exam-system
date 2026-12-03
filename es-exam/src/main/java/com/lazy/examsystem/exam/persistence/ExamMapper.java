package com.lazy.examsystem.exam.persistence;

import com.lazy.examsystem.exam.model.ExamModel.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化场次、发布名单、冻结绑定和归档信息。 */
@Mapper
public interface ExamMapper {
  String SUMMARY_COLUMNS =
      "e.id,e.context_id,e.title,CASE WHEN e.invalidation_reason IS NULL THEN e.state"
          + " ELSE 'INVALIDATED' END AS state,e.revision,e.start_at,e.end_at";

  @Select("SELECT paper_id FROM paper_snapshot WHERE org_id=#{org} AND id=#{snapshot}")
  String snapshotPaper(String org, String snapshot);

  @Select(
      "SELECT "
          + SUMMARY_COLUMNS
          + " FROM exam_activity e"
          + " WHERE e.org_id=#{org} AND e.context_id=#{context} AND e.owner_member_id<>#{member}"
          + " AND e.state<>'DISCARDED' AND e.id>#{after} AND NOT EXISTS"
          + " (SELECT 1 FROM exam_archive a WHERE a.org_id=e.org_id AND a.exam_id=e.id)"
          + " ORDER BY e.id LIMIT #{limit}")
  List<Summary> takeovers(String org, String context, String member, String after, int limit);

  @Select("SELECT * FROM exam_activity WHERE org_id=#{org} AND id=#{id}")
  Row exam(String org, String id);

  @Select(
      value = "SELECT * FROM exam_activity WHERE org_id=#{org} AND id=#{id} FOR SHARE",
      databaseId = "mysql")
  @Select("SELECT * FROM exam_activity WHERE org_id=#{org} AND id=#{id} FOR UPDATE")
  Row share(String org, String id);

  @Select("SELECT * FROM exam_activity WHERE org_id=#{org} AND id=#{id} FOR UPDATE")
  Row lock(String org, String id);

  @Insert(
      "INSERT INTO"
          + " exam_activity(id,org_id,context_id,owner_member_id,title,snapshot_id,start_at,end_at,duration_minutes,selectors_json)"
          + " VALUES(#{id},#{orgId},#{contextId},#{ownerMemberId},#{title},#{snapshotId},#{startAt},#{endAt},#{durationMinutes},#{selectorsJson})")
  void insert(Row row);

  @Update(
      "UPDATE exam_activity SET"
          + " title=#{title},snapshot_id=#{snapshotId},start_at=#{startAt},end_at=#{endAt},duration_minutes=#{durationMinutes},selectors_json=#{selectorsJson},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{orgId} AND id=#{id} AND revision=#{revision} AND state='DRAFT'")
  int configure(Row row);

  @Insert(
      "INSERT INTO exam_snapshot_binding(org_id,exam_id,snapshot_id)"
          + " VALUES(#{org},#{exam},#{snapshot})")
  void bind(String org, String exam, String snapshot);

  @Insert(
      "INSERT INTO exam_candidate(id,org_id,exam_id,member_id,member_name,snapshot_id,sources_json)"
          + " VALUES(#{id},#{org},#{examId},#{memberId},#{memberName},#{snapshotId},#{sourcesJson})")
  void candidateInsert(
      String org,
      @Param("id") String id,
      @Param("examId") String examId,
      @Param("memberId") String memberId,
      @Param("memberName") String memberName,
      @Param("snapshotId") String snapshotId,
      @Param("sourcesJson") String sourcesJson);

  @Update(
      "UPDATE exam_activity SET"
          + " state='PUBLISHED',roster_digest=#{digest},published_at=CURRENT_TIMESTAMP,revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='DRAFT'")
  int publish(String org, String id, long revision, String digest);

  @Update(
      "UPDATE exam_activity SET"
          + " state=#{state},cancellation_reason=#{reason},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int state(String org, String id, long revision, String state, String reason);

  @Update(
      "UPDATE exam_activity SET"
          + " invalidation_reason=#{reason},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}"
          + " AND state='PUBLISHED' AND invalidation_reason IS NULL")
  int invalidate(String org, String id, long revision, String reason);

  @Update(
      "UPDATE exam_activity SET"
          + " owner_member_id=#{member},revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE"
          + " org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int owner(String org, String id, long revision, String member);

  @Select("SELECT COUNT(*) FROM exam_candidate WHERE org_id=#{org} AND exam_id=#{exam}")
  long count(String org, String exam);

  @Select(
      "SELECT id,exam_id,member_id,member_name,snapshot_id,participation,sources_json FROM"
          + " exam_candidate WHERE org_id=#{org} AND exam_id=#{exam} AND id>#{after} ORDER BY id"
          + " LIMIT #{limit}")
  List<Candidate> candidates(String org, String exam, String after, int limit);

  @Select(
      "SELECT id,exam_id,member_id,member_name,snapshot_id,participation,sources_json FROM"
          + " exam_candidate WHERE org_id=#{org} AND exam_id=#{exam} AND member_id=#{member}")
  Candidate candidate(String org, String exam, String member);

  // 冻结考生行在首次作答前就存在，可用于协调答卷创建和后续结算。
  @Select(
      "SELECT id,exam_id,member_id,member_name,snapshot_id,participation,sources_json FROM"
          + " exam_candidate WHERE org_id=#{org} AND exam_id=#{exam} AND member_id=#{member}"
          + " FOR UPDATE")
  Candidate lockCandidate(String org, String exam, String member);

  @Select(
      "<script> SELECT "
          + SUMMARY_COLUMNS
          + """
 FROM exam_activity e
WHERE e.org_id=#{org} AND e.owner_member_id=#{owner} AND e.state&lt;&gt;'DISCARDED' AND e.id&gt;#{after}
<if test="context != null">
  AND e.context_id=#{context}
  AND <if test="!archived">NOT</if>
  EXISTS (SELECT 1 FROM exam_archive a WHERE a.org_id=e.org_id AND a.exam_id=e.id)
</if>
ORDER BY e.id LIMIT #{limit}
</script>
""")
  List<Summary> list(
      String org, String owner, String context, boolean archived, String after, int limit);

  @Select(
      "SELECT "
          + SUMMARY_COLUMNS
          + " FROM exam_activity e"
          + " JOIN exam_candidate c ON c.org_id=e.org_id AND c.exam_id=e.id WHERE e.org_id=#{org}"
          + " AND c.member_id=#{member} AND e.state IN ('PUBLISHED','CANCELLED') AND e.id>#{after}"
          + " ORDER BY e.id LIMIT #{limit}")
  List<Summary> mine(String org, String member, String after, int limit);

  @Select(
      "SELECT COUNT(*) FROM exam_snapshot_binding b JOIN paper_snapshot s ON s.org_id=b.org_id AND"
          + " s.id=b.snapshot_id WHERE b.org_id=#{org} AND s.paper_id=#{paper}")
  int paperHolds(String org, String paper);

  @Select(
      "SELECT COUNT(*) FROM exam_snapshot_binding WHERE org_id=#{org} AND exam_id=#{exam} AND"
          + " snapshot_id=#{snapshot}")
  int bound(String org, String exam, String snapshot);

  @Select(
      "SELECT s.id,s.paper_id,s.snapshot_no,s.title,s.max_score FROM paper_snapshot s JOIN paper p"
          + " ON p.org_id=s.org_id AND p.id=s.paper_id JOIN resource sr ON sr.org_id=s.org_id AND"
          + " sr.id=s.id JOIN resource pr ON pr.org_id=p.org_id AND pr.id=p.id WHERE"
          + " s.org_id=#{org} AND p.owner_member_id=#{member} AND p.state<>'DISCARDED' AND"
          + " sr.available=TRUE AND sr.stage='BUSINESS' AND pr.available=TRUE AND"
          + " pr.stage='BUSINESS' AND s.id>#{after} ORDER BY s.id LIMIT #{limit}")
  List<SnapshotChoice> snapshots(String org, String member, String after, int limit);

  @Select(
      "SELECT request_hash,exam_id FROM exam_request WHERE org_id=#{org} AND"
          + " actor_account_id=#{actor} AND request_key=#{key}")
  Receipt receipt(String org, String actor, String key);

  @Insert(
      "INSERT INTO exam_request(org_id,actor_account_id,request_key,request_hash,exam_id)"
          + " VALUES(#{org},#{actor},#{key},#{hash},#{exam})")
  void receiptInsert(String org, String actor, String key, String hash, String exam);

  record Archive(String id, String orgId, String examId, String spaceId, long examRevision) {}

  @Select("SELECT * FROM exam_archive WHERE org_id=#{org} AND exam_id=#{exam}")
  Archive archive(String org, String exam);

  @Select(
      "SELECT a.* FROM exam_archive a JOIN exam_roster_ref r ON r.archive_id=a.id WHERE"
          + " a.org_id=#{org} AND a.id=#{id}")
  Archive archiveById(String org, String id);

  @Insert(
      "INSERT INTO exam_archive(id,org_id,exam_id,space_id,exam_revision)"
          + " VALUES(#{id},#{orgId},#{examId},#{spaceId},#{examRevision})")
  void insertArchive(Archive archive);

  @Select(
      "SELECT COUNT(*) FROM exam_snapshot_binding b WHERE b.org_id=#{org} AND"
          + " b.snapshot_id=#{snapshot} AND NOT EXISTS (SELECT 1 FROM exam_archive a WHERE"
          + " a.org_id=b.org_id AND a.exam_id=b.exam_id)")
  int remainingBindings(String org, String snapshot);

  @Select(
      "SELECT a.id,a.org_id,a.exam_id,a.space_id,a.exam_revision,e.title FROM exam_archive a JOIN"
          + " exam_roster_ref r ON r.archive_id=a.id JOIN exam_activity e ON e.org_id=a.org_id AND"
          + " e.id=a.exam_id WHERE a.org_id=#{org} AND a.space_id=#{space} AND a.id>#{after} ORDER"
          + " BY a.id LIMIT #{limit}")
  List<com.lazy.examsystem.exam.model.GradingModel.ArchivedRoster> rosters(
      String org, String space, String after, int limit);

  @Insert("INSERT INTO exam_roster_ref(archive_id) VALUES(#{id})")
  void addRosterRef(String id);

  @Delete("DELETE FROM exam_roster_ref WHERE archive_id=#{id}")
  int removeRosterRef(String id);
}
