CREATE TABLE exam_archive (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, exam_id VARCHAR(36) NOT NULL,
 space_id VARCHAR(36) NOT NULL, exam_revision BIGINT NOT NULL,
 UNIQUE(org_id,exam_id),
 FOREIGN KEY(org_id,exam_id) REFERENCES exam_activity(org_id,id),
 FOREIGN KEY(org_id,space_id) REFERENCES space(org_id,id)
);

-- The receipt survives retirement of the roster's space entry.
CREATE TABLE exam_roster_ref (
 archive_id VARCHAR(36) PRIMARY KEY REFERENCES exam_archive(id)
);
CREATE INDEX archive_space_list ON exam_archive(org_id,space_id,id);
