CREATE TABLE resource_retirement (
 org_id VARCHAR(36) NOT NULL, resource_id VARCHAR(36) NOT NULL, observed_at TIMESTAMP NOT NULL,
 PRIMARY KEY(org_id,resource_id), FOREIGN KEY(org_id,resource_id) REFERENCES resource(org_id,id)
);
