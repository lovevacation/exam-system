ALTER TABLE space ADD COLUMN description VARCHAR(2000) NOT NULL DEFAULT '';
ALTER TABLE space ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE space ADD COLUMN public_read BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE space ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE space ADD CONSTRAINT space_status CHECK(status IN ('ACTIVE','DISABLED','DELETED'));
CREATE TABLE space_directory (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, space_id VARCHAR(36) NOT NULL,
 parent_id VARCHAR(36), name VARCHAR(200) NOT NULL, revision BIGINT NOT NULL DEFAULT 0,
 UNIQUE(org_id,space_id,id), FOREIGN KEY(org_id,space_id) REFERENCES space(org_id,id),
 FOREIGN KEY(org_id,space_id,parent_id) REFERENCES space_directory(org_id,space_id,id)
);
-- Resource registry only: concrete bodies will belong to their business modules.
CREATE TABLE resource (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, type VARCHAR(20) NOT NULL,
 stage VARCHAR(16) NOT NULL, available BOOLEAN NOT NULL DEFAULT TRUE,
 UNIQUE(org_id,id), FOREIGN KEY(org_id) REFERENCES organization(id),
 CHECK(type IN ('QUESTION','PAPER','SNAPSHOT','ATTEMPT','RESULT')),
 CHECK(stage IN ('BUSINESS','SPACE'))
);
CREATE TABLE resource_ref (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, space_id VARCHAR(36) NOT NULL,
 directory_id VARCHAR(36), resource_id VARCHAR(36) NOT NULL,
 FOREIGN KEY(org_id,space_id) REFERENCES space(org_id,id),
 FOREIGN KEY(org_id,resource_id) REFERENCES resource(org_id,id),
 FOREIGN KEY(org_id,space_id,directory_id) REFERENCES space_directory(org_id,space_id,id)
);
CREATE INDEX ref_space ON resource_ref(org_id,space_id,id);
CREATE INDEX ref_resource ON resource_ref(org_id,resource_id);
CREATE INDEX directory_parent ON space_directory(org_id,space_id,parent_id);
CREATE INDEX space_list ON space(org_id,status,id);
