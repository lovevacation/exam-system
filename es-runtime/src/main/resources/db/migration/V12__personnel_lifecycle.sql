CREATE TABLE membership_category (
 org_id VARCHAR(36) NOT NULL, node_id VARCHAR(36) NOT NULL, member_id VARCHAR(36) NOT NULL,
 category VARCHAR(10) NOT NULL, active BOOLEAN NOT NULL,
 PRIMARY KEY(org_id,node_id,member_id,category),
 FOREIGN KEY(org_id,node_id) REFERENCES org_node(org_id,id),
 FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id),
 CHECK(category IN ('STUDENT','STAFF','OTHER'))
);
INSERT INTO membership_category(org_id,node_id,member_id,category,active)
 SELECT org_id,node_id,member_id,'OTHER',TRUE FROM node_membership;
ALTER TABLE org_node ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE org_role ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;
