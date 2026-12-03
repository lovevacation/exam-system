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
      LocalDateTime finishedAt) {}

  record Policy(int sessionSeconds, int scoreSeconds) {}

  @Select("SELECT session_seconds,score_seconds FROM learning_policy WHERE org_id=#{org}")
  Policy policy(String org);

  @Insert(
      "INSERT INTO"
          + " learning_run(id,org_id,owner_id,started_at,session_end,score_end,sources_json,mode)"
          + " VALUES(#{id},#{orgId},#{ownerId},#{startedAt},#{sessionEnd},#{scoreEnd},#{sourcesJson},#{mode})")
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
      "SELECT * FROM learning_run WHERE org_id=#{org} AND owner_id=#{owner} AND id>#{after} ORDER"
          + " BY id LIMIT #{limit}")
  List<Run> page(String org, String owner, String after, int limit);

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
