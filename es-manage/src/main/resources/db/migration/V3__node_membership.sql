CREATE TABLE node_membership (
 org_id VARCHAR(36) NOT NULL, node_id VARCHAR(36) NOT NULL, member_id VARCHAR(36) NOT NULL,
 PRIMARY KEY(org_id,node_id,member_id),
 FOREIGN KEY(org_id,node_id) REFERENCES org_node(org_id,id),
 FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id)
);
CREATE INDEX membership_member ON node_membership(org_id,member_id,node_id);
