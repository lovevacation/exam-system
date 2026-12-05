package com.lazy.examsystem.exam.persistence;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 维护课堂小测、参与名单和考生提交结果。 */
@Mapper
public interface ClassroomQuizMapper {
  record Quiz(
      String id,
      String orgId,
      String contextId,
      String ownerMemberId,
      String snapshotId,
      String title,
      LocalDateTime opensAt,
      LocalDateTime closesAt,
      int durationMinutes,
      int questionCount,
      int maxAttempts,
      boolean redraw,
      String selectionStrategy) {}

  record Assignment(
      String id,
      String orgId,
      String quizId,
      String memberId,
      String memberName,
      LocalDateTime closesAt,
      long revision) {}

  record Run(
      String id,
      String orgId,
      String quizId,
      String assignmentId,
      int attemptNo,
      LocalDateTime startedAt,
      LocalDateTime deadlineAt,
      LocalDateTime submittedAt,
      String state,
      long revision,
      Long submittedFromRevision,
      String submissionHash,
      String positionsJson,
      String answersJson,
      BigDecimal score) {}

  record Due(String orgId, String quizId, String memberId) {}

  record Receipt(String requestHash, String quizId) {}

  @Select(
      """
      SELECT request_hash,quiz_id FROM classroom_quiz_request
        WHERE org_id=#{org} AND actor_account_id=#{actor} AND request_key=#{key}
      """)
  Receipt receipt(String org, String actor, String key);

  @Insert(
      """
      INSERT INTO classroom_quiz_request(org_id,actor_account_id,request_key,request_hash,quiz_id)
        VALUES (#{org},#{actor},#{key},#{hash},#{quiz})
      """)
  void recordReceipt(String org, String actor, String key, String hash, String quiz);

  @Insert(
      """
INSERT INTO classroom_quiz(id,org_id,context_id,owner_member_id,snapshot_id,title,opens_at,closes_at,
  duration_minutes,question_count,max_attempts,redraw,selection_strategy)
VALUES (#{id},#{orgId},#{contextId},#{ownerMemberId},#{snapshotId},#{title},#{opensAt},#{closesAt},
  #{durationMinutes},#{questionCount},#{maxAttempts},#{redraw},#{selectionStrategy})
""")
  void insert(Quiz quiz);

  @Select("SELECT * FROM classroom_quiz WHERE org_id=#{org} AND id=#{quiz}")
  Quiz quiz(String org, String quiz);

  @Select(
      "SELECT * FROM classroom_quiz WHERE org_id=#{org} AND owner_member_id=#{member} "
          + "AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Quiz> assigned(String org, String member, String after, int limit);

  @Select(
      """
      SELECT q.* FROM classroom_quiz q JOIN classroom_quiz_assignment a ON a.org_id=q.org_id
        AND a.quiz_id=q.id WHERE q.org_id=#{org} AND a.member_id=#{member} AND q.id>#{after}
        ORDER BY q.id LIMIT #{limit}
      """)
  List<Quiz> mine(String org, String member, String after, int limit);

  @Insert(
      "INSERT INTO classroom_quiz_assignment VALUES "
          + "(#{id},#{orgId},#{quizId},#{memberId},#{memberName},#{closesAt},#{revision})")
  void assign(Assignment assignment);

  @Select(
      "SELECT * FROM classroom_quiz_assignment WHERE org_id=#{org} AND quiz_id=#{quiz} AND"
          + " member_id=#{member}")
  Assignment enrollment(String org, String quiz, String member);

  @Select(
      "SELECT * FROM classroom_quiz_assignment WHERE org_id=#{org} AND quiz_id=#{quiz} AND"
          + " member_id=#{member} FOR UPDATE")
  Assignment lockEnrollment(String org, String quiz, String member);

  @Select(
      """
SELECT * FROM classroom_quiz_assignment WHERE org_id=#{org} AND quiz_id=#{quiz} AND id>#{after}
  ORDER BY id LIMIT #{limit}
""")
  List<Assignment> roster(String org, String quiz, String after, int limit);

  @Select("SELECT MAX(closes_at) FROM classroom_quiz_assignment WHERE org_id=#{org} AND quiz_id=#{quiz}")
  LocalDateTime lastClose(String org, String quiz);

  @Update(
      "UPDATE classroom_quiz_assignment SET closes_at=#{closes},revision=revision+1 WHERE id=#{id}"
          + " AND revision=#{revision}")
  int extend(String id, long revision, LocalDateTime closes);

  @Select(
      """
      SELECT * FROM classroom_quiz_attempt WHERE org_id=#{org} AND assignment_id=#{assignment}
        ORDER BY attempt_no DESC
      """)
  List<Run> runs(String org, String assignment);

  @Select(
      "SELECT * FROM classroom_quiz_attempt WHERE org_id=#{org} AND assignment_id=#{assignment} AND"
          + " id=#{id}")
  Run run(String org, String assignment, String id);

  @Insert(
      """
INSERT INTO classroom_quiz_attempt
  (id,org_id,quiz_id,assignment_id,attempt_no,started_at,deadline_at,state,positions_json,answers_json)
  VALUES (#{id},#{orgId},#{quizId},#{assignmentId},#{attemptNo},#{startedAt},#{deadlineAt},
    'IN_PROGRESS',#{positionsJson},'{}')
""")
  void open(Run run);

  @Update(
      """
      UPDATE classroom_quiz_attempt SET answers_json=#{answers},revision=revision+1
        WHERE id=#{id} AND revision=#{revision} AND state='IN_PROGRESS'
      """)
  int save(String id, long revision, String answers);

  @Update(
      """
UPDATE classroom_quiz_attempt SET answers_json=#{answers},state=#{state},submitted_at=#{when},
  score=#{score},submitted_from_revision=#{revision},submission_hash=#{hash},revision=revision+1
  WHERE id=#{id} AND revision=#{revision} AND state='IN_PROGRESS'
""")
  int seal(
      String id,
      long revision,
      String answers,
      String state,
      LocalDateTime when,
      BigDecimal score,
      String hash);

  @Update(
      "UPDATE classroom_quiz_attempt SET deadline_at=#{deadline} WHERE id=#{id} AND"
          + " state='IN_PROGRESS'")
  void extendRun(String id, LocalDateTime deadline);

  @Select(
      """
SELECT a.org_id,a.quiz_id,a.member_id FROM classroom_quiz_attempt r
  JOIN classroom_quiz_assignment a ON a.org_id=r.org_id AND a.quiz_id=r.quiz_id AND a.id=r.assignment_id
  WHERE r.state='IN_PROGRESS' AND r.deadline_at<=#{now}
  ORDER BY r.deadline_at,r.id LIMIT 64
""")
  List<Due> due(LocalDateTime now);
}
