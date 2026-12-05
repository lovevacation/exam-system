CREATE TABLE wrong_question (
  id VARCHAR(36) PRIMARY KEY,
  org_id VARCHAR(36) NOT NULL,
  account_id VARCHAR(36) NOT NULL,
  source_type VARCHAR(12) NOT NULL,
  activity_id VARCHAR(36) NOT NULL,
  attempt_id VARCHAR(36) NOT NULL,
  position VARCHAR(200) NOT NULL,
  earned_score DECIMAL(16,2) NOT NULL,
  max_score DECIMAL(16,2) NOT NULL,
  answer_json LONGTEXT,
  question_ref_json TEXT,
  note VARCHAR(2000) NOT NULL DEFAULT '',
  revision BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT wrong_question_org FOREIGN KEY (org_id) REFERENCES organization(id),
  CONSTRAINT wrong_question_account FOREIGN KEY (account_id) REFERENCES account(id),
  CONSTRAINT wrong_question_source UNIQUE (org_id, account_id, source_type, attempt_id, position),
  CONSTRAINT wrong_question_kind CHECK (source_type IN ('LEARNING', 'QUIZ', 'EXAM'))
);
CREATE INDEX wrong_question_owner ON wrong_question(org_id, account_id, id);
