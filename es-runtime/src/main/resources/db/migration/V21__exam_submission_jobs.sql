CREATE TABLE exam_submission_job (
 org_id VARCHAR(36) NOT NULL,
 attempt_id VARCHAR(36) NOT NULL,
 available_at TIMESTAMP NOT NULL,
 failures INTEGER NOT NULL DEFAULT 0,
 PRIMARY KEY (org_id, attempt_id),
 FOREIGN KEY (org_id, attempt_id) REFERENCES exam_attempt(org_id,id)
);
CREATE INDEX exam_submission_due ON exam_submission_job(available_at, org_id, attempt_id);
