package com.lazy.examsystem.question.persistence;

import com.lazy.examsystem.question.QuestionCatalog;
import com.lazy.examsystem.question.QuestionRows.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface QuestionMapper extends QuestionCatalog {
  @Select(
      "SELECT body_json FROM question_version WHERE org_id=#{org} AND question_id=#{question} AND"
          + " id=#{id}")
  String body(String org, String question, String id);

  @Select("SELECT * FROM question WHERE org_id=#{org} AND id=#{id}")
  Head head(String org, String id);

  @Insert(
      "INSERT INTO resource(id,org_id,type,stage,available)"
          + " VALUES(#{id},#{org},'QUESTION','BUSINESS',TRUE)")
  void register(String org, String id);

  @Update("UPDATE resource SET stage='SPACE' WHERE org_id=#{org} AND id=#{id}")
  void handoff(String org, String id);

  @Update("UPDATE resource SET available=FALSE WHERE org_id=#{org} AND id=#{id}")
  void abandon(String org, String id);

  @Insert("INSERT INTO question(id,org_id,state) VALUES(#{id},#{org},'DRAFT')")
  void insertHead(String org, String id);

  @Update("UPDATE question SET active_draft_id=#{draft} WHERE org_id=#{org} AND id=#{id}")
  void activeDraft(String org, String id, String draft);

  @Update(
      "UPDATE question SET"
          + " latest_version_id=#{version},state='ACTIVE',revision=revision+1,active_draft_id=NULL"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int publish(String org, String id, String version, long revision);

  @Update(
      "UPDATE question SET state=#{state},revision=revision+1 WHERE org_id=#{org} AND id=#{id} AND"
          + " revision=#{revision}")
  int state(String org, String id, String state, long revision);

  @Select("SELECT * FROM question_draft WHERE org_id=#{org} AND id=#{id}")
  Draft draft(String org, String id);

  @Select(
      "SELECT COUNT(*) FROM question_draft WHERE org_id=#{org} AND editor_member_id=#{member} AND"
          + " state='ACTIVE'")
  int draftCount(String org, String member);

  @Select(
      "SELECT * FROM question_draft WHERE org_id=#{org} AND editor_member_id=#{member} AND"
          + " state='ACTIVE' AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Draft> drafts(String org, String member, String after, int limit);

  @Insert(
      "INSERT INTO"
          + " question_draft(id,org_id,question_id,editor_member_id,target_space_id,target_directory_id,source_ref_id,base_version_id,base_question_revision,revision,state,content_json)"
          + " VALUES(#{id},#{orgId},#{questionId},#{editorMemberId},#{targetSpaceId},#{targetDirectoryId},#{sourceRefId},#{baseVersionId},#{baseQuestionRevision},0,'ACTIVE',#{contentJson})")
  void insertDraft(Draft draft);

  @Update(
      "UPDATE question_draft SET content_json=#{json},revision=revision+1 WHERE org_id=#{org} AND"
          + " id=#{id} AND revision=#{revision} AND state='ACTIVE'")
  int save(String org, String id, long revision, String json);

  @Update(
      "UPDATE question_draft SET"
          + " target_space_id=#{space},target_directory_id=#{directory},source_ref_id=#{ref},revision=revision+1"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='ACTIVE'")
  int plan(String org, String id, long revision, String space, String directory, String ref);

  @Update(
      "UPDATE question_draft SET"
          + " editor_member_id=#{member},target_space_id=#{space},target_directory_id=#{directory},source_ref_id=#{ref},revision=revision+1"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='ACTIVE'")
  int takeover(
      String org,
      String id,
      long revision,
      String member,
      String space,
      String directory,
      String ref);

  @Update(
      "UPDATE question_draft SET"
          + " state='COMPLETED',content_json=NULL,completed_version_id=#{version},completion_revision=#{revision},completed_ref_id=#{ref},revision=revision+1"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='ACTIVE'")
  int complete(String org, String id, long revision, String version, String ref);

  @Update(
      "UPDATE question_draft SET state='DISCARDED',content_json=NULL,revision=revision+1 WHERE"
          + " org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='ACTIVE'")
  int discard(String org, String id, long revision);

  @Insert(
      "INSERT INTO"
          + " question_version(id,org_id,question_id,version_no,type,title,tags_json,difficulty,body_json,answers_json,content_hash)"
          + " VALUES(#{id},#{orgId},#{questionId},#{versionNo},#{type},#{title},#{tagsJson},#{difficulty},#{bodyJson},#{answersJson},#{contentHash})")
  void insertVersion(Version version);

  @Select(
      "SELECT * FROM question_version WHERE org_id=#{org} AND id=#{id} AND question_id=#{question}")
  Version version(String org, String question, String id);

  @Select(
      "SELECT * FROM question_version WHERE org_id=#{org} AND question_id=#{question} AND"
          + " version_no>#{after} ORDER BY version_no LIMIT #{limit}")
  List<Version> versions(String org, String question, int after, int limit);

  @Select(
      "<script>SELECT q.id AS question_id,MIN(f.id) AS ref_id,q.state,q.revision AS"
          + " question_revision,v.id AS"
          + " version_id,v.version_no,v.type,v.title,v.tags_json,v.difficulty FROM resource_ref f"
          + " JOIN resource r ON r.org_id=f.org_id AND r.id=f.resource_id JOIN question q ON"
          + " q.org_id=r.org_id AND q.id=r.id JOIN question_version v ON v.org_id=q.org_id AND"
          + " v.id=q.latest_version_id WHERE f.org_id=#{org} AND f.space_id IN <foreach"
          + " collection='spaceIds' item='spaceId' open='(' separator=','"
          + " close=')'>#{spaceId}</foreach> AND r.type='QUESTION' AND r.stage='SPACE' AND"
          + " r.available=TRUE AND q.id>#{after}<if test='directory != null'> AND"
          + " f.directory_id=#{directory}</if><if test='type != null'> AND v.type=#{type}</if><if"
          + " test='state != null'> AND q.state=#{state}</if><if test='difficulty != null'> AND"
          + " v.difficulty=#{difficulty}</if><if test='tag != null'> AND v.tags_json LIKE #{tag}"
          + " ESCAPE '!'</if><if test='query != null'> AND (v.title LIKE #{query} ESCAPE '!' OR"
          + " v.body_json LIKE #{query} ESCAPE '!')</if><if test='requiredTags != null'><foreach"
          + " collection='requiredTags' item='requiredTag'> AND v.tags_json LIKE #{requiredTag}"
          + " ESCAPE '!' </foreach></if> GROUP BY"
          + " q.id,q.state,q.revision,v.id,v.version_no,v.type,v.title,v.tags_json,v.difficulty"
          + " ORDER BY q.id LIMIT #{limit}</script>")
  List<Summary> list(
      String org,
      List<String> spaceIds,
      String directory,
      String type,
      String state,
      String difficulty,
      String tag,
      String query,
      List<String> requiredTags,
      String after,
      int limit);

  @Select(
      "SELECT request_hash,target_id FROM question_request WHERE org_id=#{org} AND"
          + " actor_account_id=#{actor} AND operation=#{operation} AND request_key=#{key}")
  Receipt receipt(String org, String actor, String operation, String key);

  @Insert(
      "INSERT INTO"
          + " question_request(org_id,actor_account_id,operation,request_key,request_hash,target_id)"
          + " VALUES(#{org},#{actor},#{operation},#{key},#{hash},#{target})")
  void receiptInsert(
      String org, String actor, String operation, String key, String hash, String target);

  @Insert(
      "INSERT INTO"
          + " question_attachment(id,org_id,uploaded_by,file_name,mime_type,byte_size,sha256,file_data)"
          + " VALUES(#{id},#{orgId},#{uploadedBy},#{fileName},#{mimeType},#{byteSize},#{sha256},#{fileData})")
  void insertAttachment(Attachment a);

  @Select("SELECT * FROM question_attachment WHERE org_id=#{org} AND id=#{id}")
  Attachment attachment(String org, String id);

  @Insert(
      "INSERT INTO draft_attachment(org_id,draft_id,attachment_id,purpose)"
          + " VALUES(#{org},#{draft},#{file},#{purpose})")
  void draftLink(String org, String draft, String file, String purpose);

  @Select(
      "SELECT attachment_id,purpose FROM draft_attachment WHERE org_id=#{org} AND"
          + " draft_id=#{draft}")
  List<Link> draftLinks(String org, String draft);

  @Select(
      """
      SELECT a.id,a.file_name,a.mime_type,a.byte_size,d.purpose
      FROM draft_attachment d
      JOIN question_attachment a ON a.org_id=d.org_id AND a.id=d.attachment_id
      WHERE d.org_id=#{org} AND d.draft_id=#{draft} AND a.file_data IS NOT NULL
      ORDER BY a.file_name,a.id,d.purpose
      """)
  List<DraftAttachment> draftAttachments(String org, String draft);

  @Select(
      "SELECT revision FROM question_draft WHERE org_id=#{org} AND id=#{draft} AND state='ACTIVE'")
  Long activeDraftRevision(String org, String draft);

  @Select(
      "SELECT attachment_id,purpose FROM version_attachment WHERE org_id=#{org} AND"
          + " version_id=#{version}")
  List<Link> versionLinks(String org, String version);

  @Insert(
      "INSERT INTO version_attachment(org_id,version_id,attachment_id,purpose)"
          + " VALUES(#{org},#{version},#{file},#{purpose})")
  void versionLink(String org, String version, String file, String purpose);

  @Delete("DELETE FROM draft_attachment WHERE org_id=#{org} AND draft_id=#{draft}")
  void releaseDraft(String org, String draft);

  @Select(
      "SELECT (SELECT COUNT(*) FROM draft_attachment WHERE org_id=#{org} AND"
          + " attachment_id=#{file})+(SELECT COUNT(*) FROM version_attachment WHERE org_id=#{org}"
          + " AND attachment_id=#{file})+(SELECT COUNT(*) FROM resource_attachment WHERE"
          + " org_id=#{org} AND attachment_id=#{file})")
  int fileHolds(String org, String file);

  @Select(
      "SELECT COALESCE(SUM(byte_size),0) FROM question_attachment WHERE org_id=#{org} AND file_data"
          + " IS NOT NULL")
  long storedBytes(String org);

  @Update("UPDATE question_attachment SET file_data=NULL WHERE org_id=#{org} AND id=#{file}")
  void purgeFile(String org, String file);
}
