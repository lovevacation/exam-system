CREATE TABLE previous_member_binding (
 org_id VARCHAR(36) NOT NULL, member_id VARCHAR(36) NOT NULL, account_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,member_id), FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id),
 FOREIGN KEY(account_id) REFERENCES account(id)
);
