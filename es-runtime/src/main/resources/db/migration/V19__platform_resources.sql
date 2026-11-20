CREATE TABLE platform_resource (
 id VARCHAR(36) PRIMARY KEY,
 title VARCHAR(200) NOT NULL,
 description VARCHAR(4000) NOT NULL,
 published BOOLEAN NOT NULL DEFAULT FALSE,
 file_name VARCHAR(200),
 file_data LONGBLOB,
 created_by VARCHAR(36) NOT NULL,
 FOREIGN KEY(created_by) REFERENCES account(id)
);
CREATE INDEX platform_resource_public_page ON platform_resource(published,id);
