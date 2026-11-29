CREATE TABLE classroom_quiz (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, context_id VARCHAR(36) NOT NULL,
 owner_member_id VARCHAR(36) NOT NULL, snapshot_id VARCHAR(36) NOT NULL, title VARCHAR(200) NOT NULL,
 opens_at TIMESTAMP NOT NULL, closes_at TIMESTAMP NOT NULL, duration_minutes INTEGER NOT NULL,
 question_count INTEGER NOT NULL, max_attempts INTEGER NOT NULL, redraw BOOLEAN NOT NULL,
 UNIQUE(org_id,id), CHECK(opens_at<closes_at), CHECK(duration_minutes BETWEEN 1 AND 1440),
 CHECK(question_count BETWEEN 1 AND 50), CHECK(max_attempts BETWEEN 1 AND 10),
 FOREIGN KEY(org_id,context_id) REFERENCES org_node(org_id,id),
 FOREIGN KEY(org_id,owner_member_id) REFERENCES org_member(org_id,id),
 FOREIGN KEY(org_id,snapshot_id) REFERENCES paper_snapshot(org_id,id)
);
CREATE INDEX classroom_quiz_owner ON classroom_quiz(org_id,owner_member_id,id);
CREATE INDEX classroom_quiz_snapshot ON classroom_quiz(org_id,snapshot_id);

CREATE TABLE classroom_quiz_assignment (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, quiz_id VARCHAR(36) NOT NULL,
 member_id VARCHAR(36) NOT NULL, member_name VARCHAR(200) NOT NULL, closes_at TIMESTAMP NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0,
 UNIQUE(org_id,quiz_id,member_id), UNIQUE(org_id,quiz_id,id),
 FOREIGN KEY(org_id,quiz_id) REFERENCES classroom_quiz(org_id,id),
 FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id)
);
CREATE INDEX classroom_quiz_member ON classroom_quiz_assignment(org_id,member_id,quiz_id);

CREATE TABLE classroom_quiz_attempt (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, quiz_id VARCHAR(36) NOT NULL,
 assignment_id VARCHAR(36) NOT NULL, attempt_no INTEGER NOT NULL, started_at TIMESTAMP NOT NULL,
 deadline_at TIMESTAMP NOT NULL, submitted_at TIMESTAMP, state VARCHAR(20) NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0, submitted_from_revision BIGINT, submission_hash VARCHAR(64),
 positions_json LONGTEXT NOT NULL, answers_json LONGTEXT NOT NULL, score DECIMAL(12,2),
 UNIQUE(org_id,assignment_id,attempt_no), CHECK(started_at<deadline_at),
 CHECK(state IN ('IN_PROGRESS','SUBMITTED','AUTO_SUBMITTED')),
 FOREIGN KEY(org_id,quiz_id,assignment_id) REFERENCES classroom_quiz_assignment(org_id,quiz_id,id)
);
CREATE INDEX classroom_quiz_attempt_due ON classroom_quiz_attempt(state,deadline_at);

CREATE TABLE classroom_quiz_request (
 org_id VARCHAR(36) NOT NULL, actor_account_id VARCHAR(36) NOT NULL,
 request_key VARCHAR(100) NOT NULL, request_hash VARCHAR(64) NOT NULL, quiz_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,actor_account_id,request_key),
 FOREIGN KEY(org_id,quiz_id) REFERENCES classroom_quiz(org_id,id),
 FOREIGN KEY(actor_account_id) REFERENCES account(id)
);

INSERT INTO role_capability(org_id,role_id,code,allowed)
SELECT r.org_id,r.id,'QUIZ_ASSIGN',TRUE FROM org_role r
JOIN organization o ON o.id=r.org_id AND o.root_node_id=r.node_id
WHERE r.name='机构管理' AND r.parent_role_id IS NULL AND EXISTS (
 SELECT 1 FROM role_capability c WHERE c.org_id=r.org_id AND c.role_id=r.id
 AND c.code='LEVEL_MANAGE' AND c.allowed=TRUE
);
UPDATE organization SET policy_revision=policy_revision+1;
