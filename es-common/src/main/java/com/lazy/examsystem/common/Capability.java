package com.lazy.examsystem.common;

public enum Capability {
  LEVEL_MANAGE(true),
  EXAM_ORGANIZE(true),
  QUESTION_MAINTAIN(false),
  PAPER_ASSEMBLE(false),
  GRADE(false),
  SELF_LEARN(false);
  public final boolean contextual;

  Capability(boolean contextual) {
    this.contextual = contextual;
  }
}
