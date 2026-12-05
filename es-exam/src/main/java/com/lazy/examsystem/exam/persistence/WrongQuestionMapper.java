package com.lazy.examsystem.exam.persistence;

import com.lazy.examsystem.exam.model.WrongQuestion.Source;
import com.lazy.examsystem.exam.model.WrongQuestion.Summary;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 个人错题采用账号归属，机构内成员重新绑定时不会将私人记录交给新持有人。 */
@Mapper
public interface WrongQuestionMapper {
  String OWNER = "org_id=#{org} AND account_id=#{actor}";
  String SUMMARY = "id,source_type AS source,position,earned_score,max_score,note,revision,created_at";

  record Row(String id, String orgId, String accountId, Source sourceType, String activityId,
      String attemptId, String position, BigDecimal earnedScore, BigDecimal maxScore,
      String answerJson, String questionRefJson, String note, long revision, java.time.LocalDateTime createdAt) {
    public Summary summary() {
      return new Summary(id, sourceType, position, earnedScore, maxScore, note, revision, createdAt);
    }
  }

  @Select("SELECT " + SUMMARY + " FROM wrong_question WHERE " + OWNER + " AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Summary> list(String org, String actor, String after, int limit);

  @Select("SELECT * FROM wrong_question WHERE " + OWNER + " AND id=#{id}")
  Row own(String org, String actor, String id);

  @Select("SELECT * FROM wrong_question WHERE " + OWNER
      + " AND source_type=#{source} AND attempt_id=#{attempt} AND position=#{position}")
  Row saved(String org, String actor, Source source, String attempt, String position);

  @Insert("""
      INSERT INTO wrong_question(id,org_id,account_id,source_type,activity_id,attempt_id,position,
        earned_score,max_score,answer_json,question_ref_json)
      VALUES(#{id},#{org},#{actor},#{source},#{activity},#{attempt},#{position},
        #{earned},#{maximum},#{answer},#{reference})
      """)
  void insert(String id, String org, String actor, Source source, String activity, String attempt,
      String position, BigDecimal earned, BigDecimal maximum, String answer, String reference);

  @Update("UPDATE wrong_question SET answer_json=#{answer},question_ref_json=#{reference} WHERE "
      + OWNER + " AND id=#{id} AND answer_json IS NULL")
  void fillAnswer(String org, String actor, String id, String answer, String reference);

  @Update("UPDATE wrong_question SET note=#{note},revision=revision+1 WHERE " + OWNER
      + " AND id=#{id} AND revision=#{revision}")
  int note(String org, String actor, String id, long revision, String note);

  @Delete("DELETE FROM wrong_question WHERE " + OWNER + " AND id=#{id}")
  int delete(String org, String actor, String id);
}
