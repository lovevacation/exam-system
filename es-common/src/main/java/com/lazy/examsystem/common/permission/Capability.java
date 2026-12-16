package com.lazy.examsystem.common.permission;

/** 位值是 V31 起的持久化格式，禁止按枚举顺序重排或复用。上下文资格只读本层。 */
public enum Capability {
  LEVEL_MANAGE(0),
  EXAM_ORGANIZE(0),
  QUIZ_ASSIGN(0),
  QUESTION_MAINTAIN(1),
  PAPER_ASSEMBLE(2),
  GRADE(4),
  SELF_LEARN(8),
  AI_USE(16);

  public final int bit;
  public final boolean contextual;

  Capability(int bit) {
    this.bit = bit;
    this.contextual = bit == 0;
  }

  public int apply(int mask, boolean allowed) {
    return allowed ? mask | bit : mask & ~bit;
  }
}
