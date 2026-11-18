package com.lazy.examsystem.exam.persistence;

import com.lazy.examsystem.exam.GradingModel.*;
import com.lazy.examsystem.exam.GradingModel.Record;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface GradingMapper {
  @Select("SELECT * FROM exam_result WHERE org_id=#{org} AND id=#{id}")
  Row result(String org, String id);

  @Select("SELECT * FROM exam_result WHERE org_id=#{org} AND candidate_id=#{candidate}")
  Row byCandidate(String org, String candidate);

  @Insert(
      "INSERT INTO resource(id,org_id,type,stage,available)"
          + " VALUES(#{id},#{org},'RESULT','BUSINESS',TRUE)")
  void register(String org, String id);

  @Insert(
      "INSERT INTO"
          + " exam_result(id,org_id,exam_id,candidate_id,owner_member_id,attempt_id,snapshot_id,exam_title,outcome,grading_state,max_score,partial_score,total_score,items_json,finalized_at)"
          + " VALUES(#{id},#{orgId},#{examId},#{candidateId},#{ownerMemberId},#{attemptId},#{snapshotId},#{examTitle},#{outcome},#{gradingState},#{maxScore},#{partialScore},#{totalScore},#{itemsJson},#{finalizedAt})")
  void insert(Row row);

  @Select(
      "SELECT * FROM exam_result WHERE org_id=#{org} AND exam_id=#{exam} AND id>#{after} ORDER BY"
          + " id LIMIT #{limit}")
  List<Row> results(String org, String exam, String after, int limit);

  @Update(
      "UPDATE exam_result SET"
          + " grading_state=#{state},partial_score=#{partial},total_score=#{total},items_json=#{items},corrected=#{corrected},finalized_at=#{finalized},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int score(
      String org,
      String id,
      long revision,
      String state,
      BigDecimal partial,
      BigDecimal total,
      String items,
      boolean corrected,
      LocalDateTime finalized);

  @Update(
      "UPDATE exam_result SET"
          + " active_task_id=#{task},assignment_revision=assignment_revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND assignment_revision=#{revision}")
  int assign(String org, String id, long revision, String task);

  @Update(
      "UPDATE exam_result SET active_task_id=NULL WHERE org_id=#{org} AND id=#{id} AND"
          + " active_task_id=#{task}")
  int close(String org, String id, String task);

  @Select(
      "SELECT * FROM grading_task WHERE org_id=#{org} AND exam_id=#{exam} AND id>#{after} ORDER BY"
          + " id LIMIT #{limit}")
  List<Task> examTasks(String org, String exam, String after, int limit);

  @Select("SELECT * FROM grading_task WHERE org_id=#{org} AND id=#{id}")
  Task task(String org, String id);

  @Insert(
      "INSERT INTO"
          + " grading_task(id,org_id,exam_id,result_id,grader_member_id,kind,state,assignment_revision,opened_result_revision,reason)"
          + " VALUES(#{id},#{orgId},#{examId},#{resultId},#{graderMemberId},#{kind},'ACTIVE',#{assignmentRevision},#{openedResultRevision},#{reason})")
  void insertTask(Task task);

  @Update(
      "UPDATE grading_task SET state=#{state},completion_hash=#{hash},completed_at=#{time} WHERE"
          + " org_id=#{org} AND id=#{id} AND state='ACTIVE'")
  int taskState(String org, String id, String state, String hash, LocalDateTime time);

  @Select(
      "SELECT * FROM grading_task WHERE org_id=#{org} AND grader_member_id=#{member} AND"
          + " id>#{after} ORDER BY id LIMIT #{limit}")
  List<Task> tasks(String org, String member, String after, int limit);

  @Insert(
      "INSERT INTO"
          + " grading_record(id,org_id,exam_id,result_id,task_id,grader_member_id,submitted_result_revision,kind)"
          + " VALUES(#{id},#{org},#{examId},#{resultId},#{taskId},#{graderMemberId},#{submittedResultRevision},#{kind})")
  void insertRecord(
      String org,
      @Param("id") String id,
      @Param("examId") String examId,
      @Param("resultId") String resultId,
      @Param("taskId") String taskId,
      @Param("graderMemberId") String graderMemberId,
      @Param("submittedResultRevision") long revision,
      @Param("kind") String kind);

  @Select(
      "SELECT"
          + " id,exam_id,result_id,task_id,grader_member_id,submitted_result_revision,kind,completed_at"
          + " FROM grading_record WHERE org_id=#{org} AND task_id=#{task}")
  Record recordByTask(String org, String task);

  @Select(
      "SELECT"
          + " id,exam_id,result_id,task_id,grader_member_id,submitted_result_revision,kind,completed_at"
          + " FROM grading_record WHERE org_id=#{org} AND id=#{id}")
  Record record(String org, String id);

  @Select(
      "SELECT"
          + " r.id,r.exam_id,r.result_id,r.task_id,r.grader_member_id,r.submitted_result_revision,r.kind,r.completed_at"
          + " FROM grading_record r WHERE r.org_id=#{org} AND r.id>#{after} AND"
          + " (r.grader_member_id=#{member} OR EXISTS(SELECT 1 FROM exam_organizer_history h WHERE"
          + " h.org_id=r.org_id AND h.exam_id=r.exam_id AND h.member_id=#{member})) ORDER BY r.id"
          + " LIMIT #{limit}")
  List<Record> records(String org, String member, String after, int limit);

  @Select(
      "SELECT COUNT(*) FROM exam_organizer_history WHERE org_id=#{org} AND exam_id=#{exam} AND"
          + " member_id=#{member}")
  int wasOrganizer(String org, String exam, String member);

  @Insert(
      "INSERT INTO exam_organizer_history(org_id,exam_id,member_id) SELECT #{org},#{exam},#{member}"
          + " WHERE NOT EXISTS(SELECT 1 FROM exam_organizer_history WHERE org_id=#{org} AND"
          + " exam_id=#{exam} AND member_id=#{member})")
  void organizer(String org, String exam, String member);

  @Insert(
      "INSERT INTO"
          + " score_change(id,org_id,result_id,task_id,position,leaf_key,old_score,new_score,old_comment,new_comment,reason,result_revision)"
          + " VALUES(#{id},#{org},#{resultId},#{taskId},#{position},#{leafKey},#{oldScore},#{newScore},#{oldComment},#{newComment},#{reason},#{resultRevision})")
  void change(
      String org,
      String id,
      String resultId,
      String taskId,
      String position,
      String leafKey,
      BigDecimal oldScore,
      BigDecimal newScore,
      String oldComment,
      String newComment,
      String reason,
      long resultRevision);

  @Select(
      "SELECT"
          + " id,result_id,task_id,position,leaf_key,old_score,new_score,old_comment,new_comment,reason,result_revision,created_at"
          + " FROM score_change WHERE org_id=#{org} AND result_id=#{result} AND id>#{after} ORDER"
          + " BY id LIMIT #{limit}")
  List<Change> changes(String org, String result, String after, int limit);

  @Update(
      "UPDATE exam_result SET"
          + " outcome='CANCELLED',total_score=NULL,active_task_id=NULL,revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND exam_id=#{exam} AND outcome<>'CANCELLED'")
  void cancelResults(String org, String exam);

  @Update(
      "UPDATE grading_task SET state='CANCELLED' WHERE org_id=#{org} AND exam_id=#{exam} AND"
          + " state='ACTIVE'")
  void cancelTasks(String org, String exam);

  @Select("SELECT mode,revision FROM exam_result_policy WHERE org_id=#{org} AND exam_id=#{exam}")
  Policy policy(String org, String exam);

  @Insert(
      "INSERT INTO exam_result_policy(org_id,exam_id,mode,revision)"
          + " VALUES(#{org},#{exam},#{mode},1)")
  void insertPolicy(String org, String exam, String mode);

  @Update(
      "UPDATE exam_result_policy SET mode=#{mode},revision=revision+1 WHERE org_id=#{org} AND"
          + " exam_id=#{exam} AND revision=#{revision}")
  int policyUpdate(String org, String exam, long revision, String mode);
}
