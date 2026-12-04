package com.lazy.examsystem.exam.persistence;

import com.lazy.examsystem.common.logging.RequestTrace;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化交卷评分队列，通过版本条件保护并发确认与重试。 */
@Mapper
public interface SubmissionJobMapper {
  record Job(
      String orgId, String attemptId, String examId, String memberId,
      long attemptRevision, long recoveryRevision, int failures, String requestId, String recoveryRequestId) {
    public RequestTrace openTrace() {
      return recoveryRequestId == null ? new RequestTrace(requestId)
          : new RequestTrace(recoveryRequestId, requestId);
    }
  }

  record FailedJob(
      String attemptId, String candidateName, long attemptRevision, long recoveryRevision,
      int failures, LocalDateTime failedAt, String lastError) {}

  // 封卷版本、恢复版本和失败次数共同标识当前执行，拒绝旧执行的确认及失败回写。
  String CURRENT = "org_id=#{job.orgId} AND attempt_id=#{job.attemptId}"
      + " AND attempt_revision=#{job.attemptRevision} AND recovery_revision=#{job.recoveryRevision}"
      + " AND failures=#{job.failures} AND failed_at IS NULL";

  @Insert(
      "INSERT INTO exam_submission_job(org_id,attempt_id,attempt_revision,available_at,request_id)"
          + " VALUES(#{org},#{attempt},#{revision},#{now},#{requestId})")
  void insertJob(String org, String attempt, long revision, LocalDateTime now, String requestId);

  default void enqueue(String org, String attempt, long revision, LocalDateTime now) {
    insertJob(org, attempt, revision, now, RequestTrace.current());
  }

  // 暂停任务也算未完成，自动收卷与成绩归档仍需尊重这条记录。
  @Select("SELECT COUNT(*) FROM exam_submission_job WHERE org_id=#{org} AND attempt_id=#{attempt}")
  int pending(String org, String attempt);

  @Select("SELECT attempt_id FROM exam_submission_job WHERE " + CURRENT)
  String active(@Param("job") Job job);

  @Select("SELECT attempt_id FROM exam_submission_job WHERE " + CURRENT + " FOR UPDATE")
  String lockActive(@Param("job") Job job);

  @Select(
      "SELECT j.org_id,j.attempt_id,a.exam_id,c.member_id,j.attempt_revision,j.recovery_revision,j.failures,j.request_id,j.recovery_request_id"
          + " FROM exam_submission_job j JOIN exam_attempt a ON a.org_id=j.org_id AND a.id=j.attempt_id"
          + " JOIN exam_candidate c ON c.org_id=a.org_id AND c.id=a.candidate_id"
          + " WHERE j.failed_at IS NULL AND j.available_at<=#{now}"
          + " ORDER BY j.available_at,j.org_id,j.attempt_id LIMIT #{limit}")
  List<Job> due(LocalDateTime now, int limit);

  @Update(
      "UPDATE exam_submission_job SET available_at=#{next},failures=failures+1,"
          + " failed_at=#{failedAt},last_error=#{error} WHERE " + CURRENT)
  int recordFailure(Job job, LocalDateTime next, LocalDateTime failedAt, String error);

  @Select(
      "SELECT j.attempt_id,c.member_name AS candidate_name,j.attempt_revision,j.recovery_revision,"
          + " j.failures,j.failed_at,j.last_error FROM exam_submission_job j"
          + " JOIN exam_attempt a ON a.org_id=j.org_id AND a.id=j.attempt_id"
          + " JOIN exam_candidate c ON c.org_id=a.org_id AND c.id=a.candidate_id"
          + " WHERE j.org_id=#{org} AND a.exam_id=#{exam} AND j.failed_at IS NOT NULL"
          + " AND j.attempt_id>#{after} ORDER BY j.attempt_id LIMIT #{limit}")
  List<FailedJob> failed(String org, String exam, String after, int limit);

  @Update(
      "UPDATE exam_submission_job SET failures=0,failed_at=NULL,last_error=NULL,available_at=#{now},"
          + " recovery_request_id=#{requestId}, recovery_revision=recovery_revision+1 WHERE org_id=#{org} AND attempt_id=#{attempt}"
          + " AND recovery_revision=#{revision} AND failed_at IS NOT NULL AND EXISTS"
          + " (SELECT 1 FROM exam_attempt a WHERE a.org_id=#{org} AND a.id=#{attempt} AND a.exam_id=#{exam})")
  int recover(String org, String exam, String attempt, long revision, LocalDateTime now, String requestId);

  @Delete("DELETE FROM exam_submission_job WHERE " + CURRENT)
  int complete(@Param("job") Job job);
}
