package com.lazy.examsystem.exam.persistence;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化自测会话和个人学习成绩。 */
@Mapper
public interface LearningMapper {
  record Run(
      String id,
      String orgId,
      String ownerId,
      LocalDateTime startedAt,
      LocalDateTime sessionEnd,
      LocalDateTime scoreEnd,
      String sourcesJson,
      Long submittedRevision,
      long revision,
      String mode,
      LocalDateTime finishedAt,
      String testId,
      LocalDateTime answerDeadline,
      String frozenItemsJson,
      String savedAnswersJson,
      LocalDateTime feedbackAt) {}

  record Due(String orgId, String id, String accountId) {}

  record Policy(int sessionSeconds, int scoreSeconds) {}

  @Select("SELECT session_seconds,score_seconds FROM learning_policy WHERE org_id=#{org}")
  Policy policy(String org);

  @Insert(
      "INSERT INTO"
          + " learning_run(id,org_id,owner_id,started_at,session_end,score_end,sources_json,mode,"
          + " test_id,answer_deadline,frozen_items_json,saved_answers_json,feedback_at)"
          + " VALUES(#{id},#{orgId},#{ownerId},#{startedAt},#{sessionEnd},#{scoreEnd},#{sourcesJson},#{mode},"
          + " #{testId},#{answerDeadline},#{frozenItemsJson},#{savedAnswersJson},#{feedbackAt})")
  void insert(Run run);

  @Insert(
      "INSERT INTO learning_creation(id,org_id,owner_id,started_at)"
          + " VALUES(#{id},#{orgId},#{ownerId},#{startedAt})")
  void countCreation(Run run);

  @Delete("DELETE FROM learning_creation WHERE started_at<#{cutoff}")
  void purgeCreations(LocalDateTime cutoff);

  @Select("SELECT * FROM learning_run WHERE org_id=#{org} AND owner_id=#{owner} AND id=#{id}")
  Run own(String org, String owner, String id);

  @Select(
      "SELECT r.* FROM learning_run r LEFT JOIN learning_test t ON t.id=r.test_id"
          + " WHERE r.org_id=#{org} AND r.owner_id=#{owner} AND (t.id IS NULL OR t.account_id=#{actor})"
          + " AND r.id>#{after} ORDER BY r.id LIMIT #{limit}")
  List<Run> page(String org, String owner, String actor, String after, int limit);

  @Select(
      "SELECT COUNT(*) FROM learning_creation WHERE org_id=#{org} AND owner_id=#{owner} AND"
          + " started_at>=#{since}")
  int recent(String org, String owner, LocalDateTime since);

  @Update(
      "UPDATE learning_run SET submitted_revision=#{answerRevision},revision=1,finished_at=#{now}"
          + " WHERE id=#{id} AND submitted_revision IS NULL")
  int submit(String id, long answerRevision, LocalDateTime now);

  @Update("UPDATE learning_run SET revision=revision+1 WHERE id=#{id} AND revision=#{revision}")
  int advance(String id, long revision);

  @Update("""
      UPDATE learning_run SET revision=revision+1,saved_answers_json=#{answers}
      WHERE id=#{id} AND revision=#{revision} AND submitted_revision IS NULL AND answer_deadline>#{now}
      """)
  int savePlanned(String id, long revision, String answers, LocalDateTime now);

  @Select("SELECT * FROM learning_run WHERE org_id=#{org} AND id=#{id} AND test_id IS NOT NULL")
  Run planned(String org, String id);

  @Select("""
      SELECT r.org_id,r.id,t.account_id FROM learning_run r JOIN learning_test t ON t.id=r.test_id
      WHERE r.answer_deadline<=#{now} AND r.submitted_revision IS NULL
      ORDER BY r.answer_deadline,r.id LIMIT 40
      """)
  List<Due> due(LocalDateTime now);

  @Update("""
      UPDATE learning_run SET frozen_items_json=NULL,saved_answers_json=NULL
      WHERE session_end<=#{now} AND submitted_revision IS NOT NULL AND frozen_items_json IS NOT NULL
      """)
  int purgePlannedMaterials(LocalDateTime now);

  @Insert("INSERT INTO learning_score(run_id,expires_at,items_json) VALUES(#{id},#{end},#{items})")
  void score(String id, LocalDateTime end, String items);

  @Select("SELECT items_json FROM learning_score WHERE run_id=#{id} AND expires_at>#{now}")
  String items(String id, LocalDateTime now);

  @Update("UPDATE learning_score SET items_json=#{items} WHERE run_id=#{id} AND expires_at>#{now}")
  int update(String id, String items, LocalDateTime now);

  @Delete("DELETE FROM learning_score WHERE expires_at<=#{now}")
  void purge(LocalDateTime now);

  @Delete("DELETE FROM learning_run WHERE org_id=#{org} AND owner_id=#{owner} AND id=#{id}")
  int delete(String org, String owner, String id);
}
