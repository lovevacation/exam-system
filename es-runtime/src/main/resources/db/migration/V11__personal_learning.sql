CREATE TABLE learning_policy (
 org_id VARCHAR(36) PRIMARY KEY, session_seconds INTEGER NOT NULL, score_seconds INTEGER NOT NULL,
 FOREIGN KEY(org_id) REFERENCES organization(id),
 CHECK(session_seconds > 0 AND score_seconds >= session_seconds)
);
CREATE TABLE learning_run (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, owner_id VARCHAR(36) NOT NULL,
 started_at TIMESTAMP NOT NULL, session_end TIMESTAMP NOT NULL, score_end TIMESTAMP NOT NULL,
 sources_json LONGTEXT NOT NULL, submitted_revision BIGINT, revision BIGINT NOT NULL DEFAULT 0,
 FOREIGN KEY(org_id,owner_id) REFERENCES org_member(org_id,id)
);
CREATE INDEX learning_owner ON learning_run(org_id,owner_id,id);
CREATE TABLE learning_score (
 run_id VARCHAR(36) PRIMARY KEY, expires_at TIMESTAMP NOT NULL, items_json LONGTEXT NOT NULL,
 FOREIGN KEY(run_id) REFERENCES learning_run(id) ON DELETE CASCADE
);
CREATE INDEX learning_score_expiry ON learning_score(expires_at);
