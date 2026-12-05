package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.exam.model.WrongQuestion.QuestionRef;
import com.lazy.examsystem.exam.persistence.WrongQuestionMapper;
import com.lazy.examsystem.exam.persistence.WrongQuestionMapper.Row;
import com.lazy.examsystem.exam.selection.QuestionSelection.Candidate;
import com.lazy.examsystem.exam.service.LearningService.Pick;
import com.lazy.examsystem.question.service.QuestionService;
import java.io.IOException;
import org.springframework.stereotype.Component;

/** 从本人错题读取当前可用的题库引用。候选保留当时的题目版本和满分。 */
@Component
class NotebookQuestionSources {
  private final WrongQuestionMapper db;
  private final QuestionService questions;
  private final ObjectMapper json;

  NotebookQuestionSources(WrongQuestionMapper db, QuestionService questions, ObjectMapper json) {
    this.db = db;
    this.questions = questions;
    this.json = json;
  }

  QuestionRef readable(String org, String actor, Row row) {
    if (row.questionRefJson() == null) return null;
    QuestionRef ref;
    try {
      ref = json.readValue(row.questionRefJson(), QuestionRef.class);
    } catch (IOException e) {
      throw new IllegalStateException("无法读取错题引用", e);
    }
    return ref != null && ref.versionId() != null && ref.spaceId() != null && ref.refId() != null
        && questions.canReadVersion(org, actor, ref.spaceId(), ref.refId(), ref.versionId()) ? ref : null;
  }

  Candidate candidate(String org, String actor, String record) {
    var row = db.own(org, actor, record);
    require(row != null, 404, "错题记录不可访问");
    var ref = readable(org, actor, row);
    require(ref != null, 404, "原题引用不可访问");
    var version = questions.read(org, actor, ref.spaceId(), ref.refId(), ref.versionId(), false);
    require(version.state().equals("ACTIVE") && version.questionId().equals(ref.questionId()),
        409, "错题引用的题目当前不可用于自测");
    return new Candidate(ref.questionId(), new Pick(ref.spaceId(), ref.refId(), ref.versionId(), row.maxScore()));
  }
}
