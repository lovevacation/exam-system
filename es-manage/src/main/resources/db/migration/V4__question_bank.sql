CREATE TABLE question (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, state VARCHAR(16) NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0, latest_version_id VARCHAR(36), active_draft_id VARCHAR(36),
 UNIQUE(org_id,id), FOREIGN KEY(org_id,id) REFERENCES resource(org_id,id),
 CHECK(state IN ('DRAFT','ACTIVE','RETIRED','DISCARDED'))
);
CREATE TABLE question_draft (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, question_id VARCHAR(36) NOT NULL,
 editor_member_id VARCHAR(36) NOT NULL, target_space_id VARCHAR(36) NOT NULL,
 target_directory_id VARCHAR(36), source_ref_id VARCHAR(36), base_version_id VARCHAR(36),
 base_question_revision BIGINT NOT NULL, revision BIGINT NOT NULL DEFAULT 0,
 state VARCHAR(16) NOT NULL, content_json LONGTEXT, completed_version_id VARCHAR(36), completion_revision BIGINT, completed_ref_id VARCHAR(36),
 UNIQUE(org_id,id), FOREIGN KEY(org_id,question_id) REFERENCES question(org_id,id),
 FOREIGN KEY(org_id,editor_member_id) REFERENCES org_member(org_id,id),
 FOREIGN KEY(org_id,target_space_id) REFERENCES space(org_id,id),
 CHECK(state IN ('ACTIVE','COMPLETED','DISCARDED'))
);
CREATE TABLE question_version (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, question_id VARCHAR(36) NOT NULL,
 version_no INTEGER NOT NULL, type VARCHAR(20) NOT NULL, title VARCHAR(200) NOT NULL,
 tags_json VARCHAR(4096) NOT NULL, difficulty VARCHAR(16), body_json LONGTEXT NOT NULL,
 answers_json LONGTEXT NOT NULL, content_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), UNIQUE(org_id,question_id,version_no),
 FOREIGN KEY(org_id,question_id) REFERENCES question(org_id,id)
);
ALTER TABLE question ADD CONSTRAINT question_latest FOREIGN KEY(org_id,latest_version_id) REFERENCES question_version(org_id,id);
ALTER TABLE question ADD CONSTRAINT question_active_draft FOREIGN KEY(org_id,active_draft_id) REFERENCES question_draft(org_id,id);
CREATE TABLE question_attachment (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, uploaded_by VARCHAR(36) NOT NULL,
 file_name VARCHAR(200) NOT NULL, mime_type VARCHAR(100) NOT NULL,
 byte_size BIGINT NOT NULL, sha256 VARCHAR(64) NOT NULL, file_data LONGBLOB,
 UNIQUE(org_id,id), FOREIGN KEY(org_id,uploaded_by) REFERENCES org_member(org_id,id)
);
CREATE TABLE draft_attachment (
 org_id VARCHAR(36) NOT NULL, draft_id VARCHAR(36) NOT NULL, attachment_id VARCHAR(36) NOT NULL,
 purpose VARCHAR(10) NOT NULL CHECK(purpose IN ('BODY','ANSWER')),
 PRIMARY KEY(org_id,draft_id,attachment_id,purpose),
 FOREIGN KEY(org_id,draft_id) REFERENCES question_draft(org_id,id),
 FOREIGN KEY(org_id,attachment_id) REFERENCES question_attachment(org_id,id)
);
CREATE TABLE version_attachment (
 org_id VARCHAR(36) NOT NULL, version_id VARCHAR(36) NOT NULL, attachment_id VARCHAR(36) NOT NULL,
 purpose VARCHAR(10) NOT NULL CHECK(purpose IN ('BODY','ANSWER')),
 PRIMARY KEY(org_id,version_id,attachment_id,purpose),
 FOREIGN KEY(org_id,version_id) REFERENCES question_version(org_id,id),
 FOREIGN KEY(org_id,attachment_id) REFERENCES question_attachment(org_id,id)
);
CREATE TABLE question_request (
 org_id VARCHAR(36) NOT NULL, actor_account_id VARCHAR(36) NOT NULL, operation VARCHAR(20) NOT NULL,
 request_key VARCHAR(100) NOT NULL, request_hash VARCHAR(64) NOT NULL, target_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,actor_account_id,operation,request_key),
 FOREIGN KEY(org_id) REFERENCES organization(id), FOREIGN KEY(actor_account_id) REFERENCES account(id)
);
CREATE INDEX draft_editor ON question_draft(org_id,editor_member_id,state,id);
CREATE INDEX version_question ON question_version(org_id,question_id,version_no);
