CREATE TABLE account (
 id VARCHAR(36) PRIMARY KEY, login_key VARCHAR(200) NOT NULL UNIQUE,
 password_hash VARCHAR(200) NOT NULL, platform_admin BOOLEAN NOT NULL DEFAULT FALSE, active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE organization (id VARCHAR(36) PRIMARY KEY, name VARCHAR(200) NOT NULL, root_node_id VARCHAR(36) NOT NULL, policy_revision BIGINT NOT NULL DEFAULT 0);
CREATE TABLE org_member (id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, account_id VARCHAR(36) NOT NULL, name VARCHAR(200) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 UNIQUE(org_id,id), UNIQUE(org_id,account_id), FOREIGN KEY(org_id) REFERENCES organization(id), FOREIGN KEY(account_id) REFERENCES account(id));
CREATE TABLE org_node (id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, parent_id VARCHAR(36), name VARCHAR(200) NOT NULL,
 UNIQUE(org_id,id), FOREIGN KEY(org_id) REFERENCES organization(id), FOREIGN KEY(org_id,parent_id) REFERENCES org_node(org_id,id));
CREATE TABLE org_role (id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, node_id VARCHAR(36) NOT NULL, parent_role_id VARCHAR(36), name VARCHAR(200) NOT NULL, enabled BOOLEAN NOT NULL,
 UNIQUE(org_id,id), FOREIGN KEY(org_id,node_id) REFERENCES org_node(org_id,id), FOREIGN KEY(org_id,parent_role_id) REFERENCES org_role(org_id,id));
CREATE TABLE role_assignment (org_id VARCHAR(36) NOT NULL, role_id VARCHAR(36) NOT NULL, member_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,role_id,member_id), FOREIGN KEY(org_id,role_id) REFERENCES org_role(org_id,id), FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id));
CREATE TABLE role_capability (org_id VARCHAR(36) NOT NULL, role_id VARCHAR(36) NOT NULL, code VARCHAR(40) NOT NULL, allowed BOOLEAN NOT NULL,
 PRIMARY KEY(org_id,role_id,code), FOREIGN KEY(org_id,role_id) REFERENCES org_role(org_id,id));
CREATE TABLE space (id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, name VARCHAR(200) NOT NULL,
 UNIQUE(org_id,id), FOREIGN KEY(org_id) REFERENCES organization(id));
CREATE TABLE role_space_access (org_id VARCHAR(36) NOT NULL, role_id VARCHAR(36) NOT NULL, space_id VARCHAR(36) NOT NULL, access_level INTEGER NOT NULL CHECK(access_level BETWEEN 0 AND 3),
 PRIMARY KEY(org_id,role_id,space_id), FOREIGN KEY(org_id,role_id) REFERENCES org_role(org_id,id), FOREIGN KEY(org_id,space_id) REFERENCES space(org_id,id));
CREATE TABLE audit_event (id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, actor_account_id VARCHAR(36) NOT NULL, action VARCHAR(80) NOT NULL, target_id VARCHAR(36) NOT NULL, detail VARCHAR(4000) NOT NULL, occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(org_id) REFERENCES organization(id), FOREIGN KEY(actor_account_id) REFERENCES account(id));
CREATE INDEX member_account ON org_member(account_id,active);
CREATE INDEX node_parent ON org_node(org_id,parent_id);
CREATE INDEX assignment_member ON role_assignment(org_id,member_id);
CREATE INDEX audit_target ON audit_event(org_id,target_id,occurred_at);
