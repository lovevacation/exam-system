CREATE TABLE paper (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, owner_member_id VARCHAR(36) NOT NULL,
 title VARCHAR(200) NOT NULL, state VARCHAR(16) NOT NULL DEFAULT 'DRAFT', revision BIGINT NOT NULL DEFAULT 0,
 structure_json LONGTEXT NOT NULL, selections_json LONGTEXT NOT NULL, generation_json LONGTEXT,
 max_score DECIMAL(12,2) NOT NULL DEFAULT 0,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id), FOREIGN KEY(org_id,id) REFERENCES resource(org_id,id),
 FOREIGN KEY(org_id,owner_member_id) REFERENCES org_member(org_id,id),
 CHECK(state IN ('DRAFT','COMPLETED','DISCARDED'))
);
CREATE INDEX paper_owner ON paper(org_id,owner_member_id,state,id);
CREATE TABLE paper_request (
 org_id VARCHAR(36) NOT NULL, actor_account_id VARCHAR(36) NOT NULL, request_key VARCHAR(100) NOT NULL,
 request_hash VARCHAR(64) NOT NULL, paper_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,actor_account_id,request_key),
 FOREIGN KEY(org_id,paper_id) REFERENCES paper(org_id,id), FOREIGN KEY(actor_account_id) REFERENCES account(id)
);
