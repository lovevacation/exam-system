CREATE TABLE paper_snapshot (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, paper_id VARCHAR(36) NOT NULL,
 snapshot_no INTEGER NOT NULL, from_revision BIGINT NOT NULL, schema_version INTEGER NOT NULL DEFAULT 1,
 title VARCHAR(200) NOT NULL, max_score DECIMAL(12,2) NOT NULL,
 body_json LONGTEXT NOT NULL, answers_json LONGTEXT NOT NULL, content_hash VARCHAR(64) NOT NULL, submission_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), UNIQUE(org_id,paper_id,snapshot_no), UNIQUE(org_id,paper_id,from_revision),
 FOREIGN KEY(org_id,id) REFERENCES resource(org_id,id),
 FOREIGN KEY(org_id,paper_id) REFERENCES paper(org_id,id)
);
ALTER TABLE paper ADD COLUMN latest_snapshot_id VARCHAR(36);
ALTER TABLE paper ADD CONSTRAINT paper_latest_snapshot FOREIGN KEY(org_id,latest_snapshot_id) REFERENCES paper_snapshot(org_id,id);
-- Generic attachment retention: a snapshot owns its file lifetime independently of source versions.
CREATE TABLE resource_attachment (
 org_id VARCHAR(36) NOT NULL, resource_id VARCHAR(36) NOT NULL,
 part_key VARCHAR(200) NOT NULL, attachment_id VARCHAR(36) NOT NULL,
 purpose VARCHAR(10) NOT NULL CHECK(purpose IN ('BODY','ANSWER')),
 PRIMARY KEY(org_id,resource_id,part_key,attachment_id,purpose),
 FOREIGN KEY(org_id,resource_id) REFERENCES resource(org_id,id),
 FOREIGN KEY(org_id,attachment_id) REFERENCES question_attachment(org_id,id)
);
CREATE INDEX attachment_resource_holds ON resource_attachment(org_id,attachment_id);
-- V5 COMPLETED rows held references only. Never fabricate a snapshot without a fresh authorization check.
UPDATE paper SET state='DRAFT',revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE state='COMPLETED';
