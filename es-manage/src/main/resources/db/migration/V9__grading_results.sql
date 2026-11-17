CREATE TABLE exam_result (
 id VARCHAR(36) PRIMARY KEY, org_id VARCHAR(36) NOT NULL, exam_id VARCHAR(36) NOT NULL,
 candidate_id VARCHAR(36) NOT NULL, owner_member_id VARCHAR(36) NOT NULL, attempt_id VARCHAR(36),snapshot_id VARCHAR(36) NOT NULL,
 exam_title VARCHAR(200) NOT NULL, outcome VARCHAR(16) NOT NULL CHECK(outcome IN ('NORMAL','ABSENT','CANCELLED')),
 grading_state VARCHAR(16) NOT NULL CHECK(grading_state IN ('PENDING','PARTIAL','FINAL')),
 max_score DECIMAL(12,2) NOT NULL,partial_score DECIMAL(12,2) NOT NULL,total_score DECIMAL(12,2),items_json LONGTEXT NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0,assignment_revision BIGINT NOT NULL DEFAULT 0,active_task_id VARCHAR(36),corrected BOOLEAN NOT NULL DEFAULT FALSE,
 finalized_at TIMESTAMP,created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id),UNIQUE(org_id,candidate_id),UNIQUE(org_id,exam_id,id),
 FOREIGN KEY(org_id,exam_id,candidate_id,snapshot_id) REFERENCES exam_candidate(org_id,exam_id,id,snapshot_id),
 FOREIGN KEY(org_id,owner_member_id) REFERENCES org_member(org_id,id),FOREIGN KEY(org_id,attempt_id) REFERENCES exam_attempt(org_id,id)
);
CREATE TABLE grading_task (
 id VARCHAR(36) PRIMARY KEY,org_id VARCHAR(36) NOT NULL,exam_id VARCHAR(36) NOT NULL,result_id VARCHAR(36) NOT NULL,
 grader_member_id VARCHAR(36) NOT NULL,kind VARCHAR(16) NOT NULL CHECK(kind IN ('GRADE','CORRECTION')),
 state VARCHAR(16) NOT NULL CHECK(state IN ('ACTIVE','REPLACED','COMPLETED','CANCELLED')),
 assignment_revision BIGINT NOT NULL,opened_result_revision BIGINT NOT NULL,reason VARCHAR(2000) NOT NULL,
 completion_hash VARCHAR(64),created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,completed_at TIMESTAMP,
 UNIQUE(org_id,id),UNIQUE(org_id,result_id,id),UNIQUE(org_id,result_id,assignment_revision),
 FOREIGN KEY(org_id,exam_id,result_id) REFERENCES exam_result(org_id,exam_id,id),FOREIGN KEY(org_id,grader_member_id) REFERENCES org_member(org_id,id)
);
ALTER TABLE exam_result ADD CONSTRAINT active_grading_task FOREIGN KEY(org_id,id,active_task_id) REFERENCES grading_task(org_id,result_id,id);
CREATE TABLE grading_record (
 id VARCHAR(36) PRIMARY KEY,org_id VARCHAR(36) NOT NULL,exam_id VARCHAR(36) NOT NULL,result_id VARCHAR(36) NOT NULL,task_id VARCHAR(36) NOT NULL,
 grader_member_id VARCHAR(36) NOT NULL,submitted_result_revision BIGINT NOT NULL,kind VARCHAR(16) NOT NULL,completed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(org_id,id),UNIQUE(org_id,task_id),FOREIGN KEY(org_id,result_id,task_id) REFERENCES grading_task(org_id,result_id,id)
);
CREATE TABLE score_change (
 id VARCHAR(36) PRIMARY KEY,org_id VARCHAR(36) NOT NULL,result_id VARCHAR(36) NOT NULL,task_id VARCHAR(36) NOT NULL,
 position VARCHAR(200) NOT NULL,leaf_key VARCHAR(200) NOT NULL,old_score DECIMAL(12,2),new_score DECIMAL(12,2) NOT NULL,
 old_comment VARCHAR(2000) NOT NULL,new_comment VARCHAR(2000) NOT NULL,reason VARCHAR(2000) NOT NULL,result_revision BIGINT NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(org_id,result_id,task_id) REFERENCES grading_task(org_id,result_id,id)
);
CREATE TABLE exam_organizer_history (
 org_id VARCHAR(36) NOT NULL,exam_id VARCHAR(36) NOT NULL,member_id VARCHAR(36) NOT NULL,PRIMARY KEY(org_id,exam_id,member_id),
 FOREIGN KEY(org_id,exam_id) REFERENCES exam_activity(org_id,id),FOREIGN KEY(org_id,member_id) REFERENCES org_member(org_id,id)
);
INSERT INTO exam_organizer_history(org_id,exam_id,member_id) SELECT org_id,id,owner_member_id FROM exam_activity;
CREATE TABLE exam_result_policy (
 org_id VARCHAR(36) NOT NULL,exam_id VARCHAR(36) NOT NULL,mode VARCHAR(16) NOT NULL DEFAULT 'HIDDEN' CHECK(mode IN ('HIDDEN','SCORE','DETAILS')),
 revision BIGINT NOT NULL DEFAULT 0,PRIMARY KEY(org_id,exam_id),FOREIGN KEY(org_id,exam_id) REFERENCES exam_activity(org_id,id)
);
CREATE INDEX result_exam_list ON exam_result(org_id,exam_id,id);
CREATE INDEX grader_tasks ON grading_task(org_id,grader_member_id,id);
CREATE INDEX grading_records_result ON grading_record(org_id,result_id,id);
CREATE INDEX score_change_result ON score_change(org_id,result_id,result_revision);
