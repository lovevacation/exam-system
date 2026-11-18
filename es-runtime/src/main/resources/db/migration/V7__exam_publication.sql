CREATE TABLE exam_activity (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, context_id VARCHAR(36) NOT NULL,
 owner_member_id VARCHAR(36) NOT NULL, title VARCHAR(200) NOT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'DRAFT' CHECK(state IN ('DRAFT','PUBLISHED','CANCELLED','DISCARDED')),
 snapshot_id VARCHAR(36) NOT NULL, start_at TIMESTAMP NOT NULL, end_at TIMESTAMP NOT NULL,
 duration_minutes INTEGER NOT NULL CHECK(duration_minutes > 0 AND duration_minutes <= 10080),
 selectors_json LONGTEXT NOT NULL, revision BIGINT NOT NULL DEFAULT 0, roster_digest VARCHAR(64),
 cancellation_reason VARCHAR(2000), published_at TIMESTAMP,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), CHECK(start_at < end_at),
 FOREIGN KEY(org_id) REFERENCES organization(id),
 FOREIGN KEY(org_id,context_id) REFERENCES org_node(org_id,id),
 FOREIGN KEY(org_id,owner_member_id) REFERENCES org_member(org_id,id),
 FOREIGN KEY(org_id,snapshot_id) REFERENCES paper_snapshot(org_id,id)
);
-- Binding is a business retention relationship; the snapshot body is never copied here.
CREATE TABLE exam_snapshot_binding (
 org_id VARCHAR(36) NOT NULL, exam_id VARCHAR(36) NOT NULL, snapshot_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,exam_id), UNIQUE(org_id,exam_id,snapshot_id),
 FOREIGN KEY(org_id,exam_id) REFERENCES exam_activity(org_id,id),
 FOREIGN KEY(org_id,snapshot_id) REFERENCES paper_snapshot(org_id,id)
);
CREATE INDEX snapshot_exam_holds ON exam_snapshot_binding(org_id,snapshot_id);
CREATE TABLE exam_candidate (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, exam_id VARCHAR(36) NOT NULL,
 member_id VARCHAR(36) NOT NULL, member_name VARCHAR(200) NOT NULL, snapshot_id VARCHAR(36) NOT NULL,
 participation VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED' CHECK(participation IN ('NOT_STARTED','IN_PROGRESS','SUBMITTED','ABSENT')),
 sources_json LONGTEXT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), UNIQUE(org_id,exam_id,member_id),
 FOREIGN KEY(org_id,exam_id,snapshot_id) REFERENCES exam_snapshot_binding(org_id,exam_id,snapshot_id),
 FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id)
);
CREATE INDEX candidate_person_exam ON exam_candidate(org_id,member_id,exam_id);
CREATE INDEX exam_owner_list ON exam_activity(org_id,owner_member_id,id);
CREATE TABLE exam_request (
 org_id VARCHAR(36) NOT NULL, actor_account_id VARCHAR(36) NOT NULL, request_key VARCHAR(100) NOT NULL,
 request_hash VARCHAR(64) NOT NULL, exam_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,actor_account_id,request_key),
 FOREIGN KEY(org_id,exam_id) REFERENCES exam_activity(org_id,id),
 FOREIGN KEY(actor_account_id) REFERENCES account(id)
);
