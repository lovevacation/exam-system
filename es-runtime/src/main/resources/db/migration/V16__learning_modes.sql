ALTER TABLE learning_run ADD COLUMN mode VARCHAR(16) NOT NULL DEFAULT 'SELF_TEST';
ALTER TABLE learning_run ADD COLUMN finished_at TIMESTAMP NULL;
CREATE TABLE learning_creation (
 id VARCHAR(36) PRIMARY KEY,org_id VARCHAR(36) NOT NULL,owner_id VARCHAR(36) NOT NULL,started_at TIMESTAMP NOT NULL,
 FOREIGN KEY(org_id,owner_id) REFERENCES org_member(org_id,id)
);
INSERT INTO learning_creation(id,org_id,owner_id,started_at) SELECT id,org_id,owner_id,started_at FROM learning_run;
CREATE INDEX learning_creation_rate ON learning_creation(org_id,owner_id,started_at);
