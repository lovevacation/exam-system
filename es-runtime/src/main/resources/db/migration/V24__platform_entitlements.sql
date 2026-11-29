CREATE TABLE account_vip (
 account_id VARCHAR(36) PRIMARY KEY,
 starts_at DATETIME(6) NOT NULL,
 expires_at DATETIME(6) NOT NULL,
 revoked_at DATETIME(6) NULL,
 revision BIGINT NOT NULL DEFAULT 1,
 updated_by VARCHAR(36) NOT NULL,
 FOREIGN KEY (account_id) REFERENCES account(id),
 FOREIGN KEY (updated_by) REFERENCES account(id),
 CHECK (starts_at < expires_at)
);

INSERT INTO role_capability(org_id,role_id,code,allowed)
SELECT r.org_id,r.id,'AI_USE',TRUE FROM org_role r
JOIN organization o ON o.id=r.org_id AND o.root_node_id=r.node_id
WHERE r.name='机构管理' AND r.parent_role_id IS NULL AND EXISTS (
 SELECT 1 FROM role_capability c WHERE c.org_id=r.org_id AND c.role_id=r.id
 AND c.code='LEVEL_MANAGE' AND c.allowed=TRUE
);
UPDATE organization SET policy_revision=policy_revision+1;
