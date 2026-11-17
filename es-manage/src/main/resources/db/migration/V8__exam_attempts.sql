ALTER TABLE exam_candidate ADD CONSTRAINT candidate_attempt_scope UNIQUE(org_id,exam_id,id,snapshot_id);
CREATE TABLE exam_attempt (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, exam_id VARCHAR(36) NOT NULL,
 candidate_id VARCHAR(36) NOT NULL, snapshot_id VARCHAR(36) NOT NULL,
 started_at TIMESTAMP NOT NULL, deadline_at TIMESTAMP NOT NULL, submitted_at TIMESTAMP,
 state VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS' CHECK(state IN ('IN_PROGRESS','SUBMITTED','AUTO_SUBMITTED','CANCELLED')),
 answers_json LONGTEXT NOT NULL, revision BIGINT NOT NULL DEFAULT 0,
 submitted_from_revision BIGINT, submission_hash VARCHAR(64), updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), UNIQUE(org_id,candidate_id), CHECK(started_at < deadline_at),
 FOREIGN KEY(org_id,id) REFERENCES resource(org_id,id),
 FOREIGN KEY(org_id,exam_id,candidate_id,snapshot_id) REFERENCES exam_candidate(org_id,exam_id,id,snapshot_id)
);
CREATE INDEX attempt_deadlines ON exam_attempt(state,deadline_at,org_id,exam_id);
