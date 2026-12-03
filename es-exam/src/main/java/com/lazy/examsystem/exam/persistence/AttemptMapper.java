package com.lazy.examsystem.exam.persistence;

import com.lazy.examsystem.exam.model.AttemptModel.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化作答快照、修订和考生参与状态。 */
@Mapper
public interface AttemptMapper {
  @Select("SELECT * FROM exam_attempt WHERE org_id=#{org} AND candidate_id=#{candidate}")
  Row attempt(String org, String candidate);

  @Insert(
      "INSERT INTO resource(id,org_id,type,stage,available)"
          + " VALUES(#{id},#{org},'ATTEMPT','BUSINESS',TRUE)")
  void register(String org, String id);

  @Insert(
      "INSERT INTO"
          + " exam_attempt(id,org_id,exam_id,candidate_id,snapshot_id,started_at,deadline_at,answers_json)"
          + " VALUES(#{id},#{orgId},#{examId},#{candidateId},#{snapshotId},#{startedAt},#{deadlineAt},'{}')")
  void insert(Row row);

  @Update(
      "UPDATE exam_attempt SET"
          + " answers_json=#{answers},revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE"
          + " org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='IN_PROGRESS'")
  int save(String org, String id, long revision, String answers);

  // 手动交卷和自动收卷共用状态及修订号条件，已经封存的答卷无法再次写入。
  @Update(
      "UPDATE exam_attempt SET"
          + " answers_json=#{answers},state=#{state},submitted_at=#{submittedAt},submitted_from_revision=#{revision},submission_hash=#{hash},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision} AND state='IN_PROGRESS'")
  int seal(
      String org,
      String id,
      long revision,
      String answers,
      String state,
      LocalDateTime submittedAt,
      String hash);

  @Update(
      "UPDATE exam_candidate SET participation=#{state} WHERE org_id=#{org} AND id=#{candidate}")
  void participation(String org, String candidate, String state);

  @Update(
      "UPDATE exam_attempt SET state='CANCELLED',revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND exam_id=#{exam} AND state='IN_PROGRESS'")
  int cancel(String org, String exam);

  @Update(
      "UPDATE exam_attempt SET state='CANCELLED',revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND state='IN_PROGRESS'")
  int cancelAttempt(String org, String id);

  @Select(
      "SELECT e.org_id,e.id AS exam_id,c.member_id FROM exam_activity e JOIN exam_candidate c ON"
          + " c.org_id=e.org_id AND c.exam_id=e.id LEFT JOIN exam_attempt a ON a.org_id=c.org_id"
          + " AND a.candidate_id=c.id WHERE (e.state='PUBLISHED' AND ((a.state='IN_PROGRESS' AND"
          + " a.deadline_at<=#{now}) OR (c.participation='NOT_STARTED' AND e.end_at<=#{now}))) OR"
          + " (e.state='CANCELLED' AND a.state='IN_PROGRESS') OR (e.state='PUBLISHED' AND"
          + " c.participation IN ('SUBMITTED','ABSENT') AND NOT EXISTS(SELECT 1 FROM exam_result r"
          + " WHERE r.org_id=c.org_id AND r.candidate_id=c.id) AND NOT EXISTS("
          + " SELECT 1 FROM exam_submission_job j WHERE j.org_id=a.org_id AND j.attempt_id=a.id))"
          + " ORDER BY e.org_id,e.id,c.id LIMIT"
          + " #{limit}")
  List<Due> due(LocalDateTime now, int limit);

  @Select(
      "SELECT id,exam_id,member_id,member_name,snapshot_id,participation,sources_json FROM"
          + " exam_candidate WHERE org_id=#{org} AND exam_id=#{exam} ORDER BY id")
  List<com.lazy.examsystem.exam.model.ExamModel.Candidate> candidates(String org, String exam);

  @Select("SELECT * FROM exam_attempt WHERE org_id=#{org} AND id=#{id}")
  Row byId(String org, String id);
}
