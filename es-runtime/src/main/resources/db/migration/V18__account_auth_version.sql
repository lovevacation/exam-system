ALTER TABLE account ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 1;

CREATE TABLE auth_invalidation (
 id VARCHAR(36) PRIMARY KEY, account_id VARCHAR(36) NOT NULL, queued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(account_id) REFERENCES account(id)
);
CREATE INDEX auth_invalidation_pending ON auth_invalidation(queued_at,id);
