package com.lazy.examsystem.space.persistence;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 定位无保留关系的资源并清除到期正文。 */
@Mapper
public interface RetirementMapper {
  record Candidate(String orgId, String resourceId, String type, LocalDateTime observedAt) {}

  // 正式成绩永久保留。题目、快照和答卷在失去全部引用与业务持有之后才有资格清理。
  // 小测引用的同一份快照即使已被正式考试归档，仍由小测持有。
  String ELIGIBLE =
      """
FROM resource r LEFT JOIN resource_retirement t ON r.id=t.resource_id AND r.org_id=t.org_id
WHERE r.stage='SPACE' AND r.available=TRUE AND r.type IN ('QUESTION','ATTEMPT','SNAPSHOT')
AND NOT EXISTS (SELECT 1 FROM resource_ref f WHERE f.org_id=r.org_id AND f.resource_id=r.id)
AND NOT EXISTS (SELECT 1 FROM question_draft d WHERE d.org_id=r.org_id AND d.question_id=r.id AND d.state='ACTIVE')
AND NOT EXISTS (SELECT 1 FROM exam_result g WHERE g.org_id=r.org_id AND g.active_task_id IS NOT NULL AND
 (g.attempt_id=r.id OR g.snapshot_id=r.id))
AND NOT EXISTS (SELECT 1 FROM exam_activity e WHERE e.org_id=r.org_id AND e.snapshot_id=r.id
  AND e.state IN ('DRAFT','PUBLISHED') AND NOT EXISTS
  (SELECT 1 FROM exam_archive a WHERE a.org_id=e.org_id AND a.exam_id=e.id))
AND NOT EXISTS (SELECT 1 FROM classroom_quiz q WHERE q.org_id=r.org_id AND q.snapshot_id=r.id)
""";

  @Select(
      "SELECT r.org_id,r.id AS resource_id,r.type,t.observed_at "
          + ELIGIBLE
          + " AND (t.observed_at IS NULL OR t.observed_at<=#{cutoff}) ORDER BY r.id LIMIT 100")
  List<Candidate> candidates(LocalDateTime cutoff);

  @Select(
      "SELECT r.org_id,r.id AS resource_id,r.type,t.observed_at "
          + ELIGIBLE
          + " AND r.id=#{id} AND r.org_id=#{org}")
  Candidate eligible(String org, String id);

  @Insert(
      "INSERT INTO resource_retirement(org_id,resource_id,observed_at) VALUES(#{org},#{id},#{now})")
  void mark(String org, String id, LocalDateTime now);

  @Update("UPDATE resource SET available=FALSE WHERE org_id=#{org} AND id=#{id}")
  void retire(String org, String id);

  @Update("UPDATE exam_attempt SET answers_json='{}' WHERE org_id=#{org} AND id=#{id}")
  void clearAttempt(String org, String id);

  @Update(
      "UPDATE paper_snapshot SET body_json='{}',answers_json='{}' WHERE org_id=#{org} AND id=#{id}")
  void clearSnapshot(String org, String id);

  @Delete("DELETE FROM resource_attachment WHERE org_id=#{org} AND resource_id=#{id}")
  void releaseSnapshot(String org, String id);

  @Update(
      "UPDATE question_version SET body_json='{}',answers_json='{}' WHERE org_id=#{org} AND"
          + " question_id=#{id}")
  void clearQuestion(String org, String id);

  @Update(
      "UPDATE question_draft SET content_json=NULL WHERE org_id=#{org} AND question_id=#{id} AND"
          + " state<>'ACTIVE'")
  void clearDrafts(String org, String id);

  @Delete(
      "DELETE FROM version_attachment WHERE org_id=#{org} AND version_id IN (SELECT id FROM"
          + " question_version WHERE org_id=#{org} AND question_id=#{id})")
  void releaseQuestion(String org, String id);

  @Update(
      """
UPDATE question_attachment SET file_data=NULL WHERE org_id=#{org} AND file_data IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM resource_attachment l WHERE l.attachment_id=question_attachment.id)
AND NOT EXISTS (SELECT 1 FROM draft_attachment l WHERE l.attachment_id=question_attachment.id)
AND NOT EXISTS (SELECT 1 FROM version_attachment l WHERE l.attachment_id=question_attachment.id)
""")
  void clearOrphans(String org);
}
