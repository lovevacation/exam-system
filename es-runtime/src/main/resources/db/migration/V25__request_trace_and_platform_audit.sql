ALTER TABLE audit_event ADD COLUMN request_id VARCHAR(36);
ALTER TABLE exam_submission_job ADD COLUMN request_id VARCHAR(36);

CREATE TABLE platform_audit_event (
  id VARCHAR(36) PRIMARY KEY,
  actor_account_id VARCHAR(36) NOT NULL,
  action VARCHAR(80) NOT NULL,
  target_id VARCHAR(36) NOT NULL,
  request_id VARCHAR(36),
  occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT platform_audit_actor FOREIGN KEY (actor_account_id) REFERENCES account(id)
);
CREATE INDEX platform_audit_time ON platform_audit_event(occurred_at, id);
CREATE INDEX audit_event_time ON audit_event(occurred_at, id);
