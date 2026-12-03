package com.lazy.examsystem.common.permission;

/** 定义可授予机构身份的业务管理能力。 */
public enum Capability {
  LEVEL_MANAGE(true),
  EXAM_ORGANIZE(true),
  QUIZ_ASSIGN(true),
  QUESTION_MAINTAIN(false),
  PAPER_ASSEMBLE(false),
  GRADE(false),
  SELF_LEARN(false),
  AI_USE(false);
  public final boolean contextual;

  Capability(boolean contextual) {
    this.contextual = contextual;
  }
}
