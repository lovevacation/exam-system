package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.exam.model.AttemptModel.Answer;
import com.lazy.examsystem.exam.model.ExamModel.Page;
import com.lazy.examsystem.exam.model.WrongQuestion.*;
import com.lazy.examsystem.exam.persistence.WrongQuestionMapper;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.persistence.OrgMapper;
import com.lazy.examsystem.question.service.QuestionService;
import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只从本人已判分的正式业务记录捕获原作答，题目引用每次读取时重新鉴权。 */
@Service
@Transactional
public class WrongQuestionService {
  private final WrongQuestionMapper db;
  private final OrganizationAccess access;
  private final OrgMapper orgs;
  private final LearningService learning;
  private final ClassroomQuizService quizzes;
  private final GradingService grades;
  private final QuestionService questions;
  private final ObjectMapper json;

  public WrongQuestionService(WrongQuestionMapper db, OrganizationAccess access, OrgMapper orgs,
      LearningService learning, ClassroomQuizService quizzes, GradingService grades,
      QuestionService questions, ObjectMapper json) {
    this.db = db;
    this.access = access;
    this.orgs = orgs;
    this.learning = learning;
    this.quizzes = quizzes;
    this.grades = grades;
    this.questions = questions;
    this.json = json;
  }

  public Summary mark(String org, String actor, Source source, String activity, String attempt, String position) {
    require((source == Source.QUIZ) == (attempt != null && !attempt.isBlank()), 400, "小测须指定原答卷编号");
    require(orgs.lock(org) != null, 404, "机构不存在");
    access.member(org, actor);
    var original = switch (source) {
      case LEARNING -> learning.wrongQuestion(org, actor, activity, position);
      case QUIZ -> quizzes.wrongQuestion(org, actor, activity, attempt, position);
      case EXAM -> grades.wrongQuestion(org, actor, activity, position);
    };
    var saved = db.saved(org, actor, source, original.attemptId(), position);
    String answer = original.answerAvailable() ? encode(original.answer()) : null;
    String ref = encode(original.reference());
    if (saved != null) {
      if (saved.answerJson() == null && answer != null) db.fillAnswer(org, actor, saved.id(), answer, ref);
      return saved.summary();
    }
    String id = UUID.randomUUID().toString();
    db.insert(id, org, actor, source, activity, original.attemptId(), position,
        original.score().earned(), original.score().maximum(), answer, ref);
    return db.own(org, actor, id).summary();
  }

  @Transactional(readOnly = true)
  public Page<Summary> list(String org, String actor, String after, int limit) {
    access.member(org, actor);
    require(limit > 0 && limit <= 100 && after.length() <= 36, 400, "分页参数不合法");
    var rows = db.list(org, actor, after, limit + 1);
    return rows.size() > limit ? new Page<>(rows.subList(0, limit), rows.get(limit - 1).id())
        : new Page<>(rows, null);
  }

  @Transactional(readOnly = true)
  public Detail detail(String org, String actor, String id) {
    var row = own(org, actor, id);
    boolean answerVisible = row.answerJson() != null &&
        (row.sourceType() != Source.EXAM || grades.notebookExamDetailsOpen(org, row.activityId()));
    var ref = decode(row.questionRefJson(), QuestionRef.class);
    if (ref != null && (ref.versionId() == null || ref.spaceId() == null || ref.refId() == null
        || !questions.canReadVersion(org, actor, ref.spaceId(), ref.refId(), ref.versionId()))) ref = null;
    return new Detail(row.summary(), answerVisible,
        answerVisible ? decode(row.answerJson(), Answer.class) : null, ref);
  }

  public Summary note(String org, String actor, String id, long revision, String content) {
    own(org, actor, id);
    require(db.note(org, actor, id, revision, content) == 1, 409, "错题备注已变化，请重新读取");
    return db.own(org, actor, id).summary();
  }

  public void delete(String org, String actor, String id) {
    own(org, actor, id);
    require(db.delete(org, actor, id) == 1, 404, "错题记录不可访问");
  }

  private WrongQuestionMapper.Row own(String org, String actor, String id) {
    access.member(org, actor);
    var row = db.own(org, actor, id);
    require(row != null, 404, "错题记录不可访问");
    return row;
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (IOException e) {
      throw new IllegalStateException("无法保存错题记录", e);
    }
  }

  private <T> T decode(String value, Class<T> type) {
    if (value == null) return null;
    try {
      return json.readValue(value, type);
    } catch (IOException e) {
      throw new IllegalStateException("无法读取错题记录", e);
    }
  }
}
