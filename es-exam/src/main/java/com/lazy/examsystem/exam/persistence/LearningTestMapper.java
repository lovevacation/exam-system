package com.lazy.examsystem.exam.persistence;

import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化自测计划与已占用的作答次数。 */
@Mapper
public interface LearningTestMapper {
  record Row(String id, String orgId, String ownerId, String accountId, String title,
      String settingsJson, String selectionJson, String firstPicksJson, int attemptsStarted,
      String latestRunId) {}

  @Insert("""
      INSERT INTO learning_test(id,org_id,owner_id,account_id,title,settings_json,selection_json)
      VALUES(#{id},#{orgId},#{ownerId},#{accountId},#{title},#{settingsJson},#{selectionJson})
      """)
  void insert(Row row);

  @Select("SELECT * FROM learning_test WHERE org_id=#{org} AND id=#{id}")
  Row byId(String org, String id);

  @Select("""
      SELECT * FROM learning_test WHERE org_id=#{org} AND account_id=#{actor}
        AND owner_id=#{owner} AND id>#{after} ORDER BY id LIMIT #{limit}
      """)
  List<Row> list(String org, String actor, String owner, String after, int limit);

  @Update("""
      UPDATE learning_test SET attempts_started=attempts_started+1,latest_run_id=#{run},
        first_picks_json=COALESCE(first_picks_json,#{firstPicks})
      WHERE id=#{test} AND attempts_started=#{previous}
      """)
  int recordStart(String test, int previous, String run, String firstPicks);
}
