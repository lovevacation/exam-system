CREATE TABLE org_command_receipt (
 org_id VARCHAR(36) NOT NULL, actor_id VARCHAR(36) NOT NULL, operation VARCHAR(32) NOT NULL,
 request_key VARCHAR(100) NOT NULL, request_hash VARCHAR(64) NOT NULL, response_json VARCHAR(4000) NOT NULL,
 expires_at TIMESTAMP NOT NULL,
 PRIMARY KEY(org_id,actor_id,operation,request_key),
 FOREIGN KEY(org_id) REFERENCES organization(id), FOREIGN KEY(actor_id) REFERENCES account(id)
);
CREATE INDEX org_receipt_expiry ON org_command_receipt(expires_at);
