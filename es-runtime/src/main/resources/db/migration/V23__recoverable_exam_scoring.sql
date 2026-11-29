ALTER TABLE exam_submission_job ADD COLUMN attempt_revision BIGINT NOT NULL DEFAULT 0;
UPDATE exam_submission_job
SET attempt_revision = (SELECT a.revision FROM exam_attempt a
                        WHERE a.org_id=exam_submission_job.org_id AND a.id=exam_submission_job.attempt_id);
ALTER TABLE exam_submission_job ADD COLUMN recovery_revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE exam_submission_job ADD COLUMN failed_at TIMESTAMP NULL;
ALTER TABLE exam_submission_job ADD COLUMN last_error VARCHAR(120);
CREATE INDEX exam_submission_ready ON exam_submission_job(failed_at,available_at,org_id,attempt_id);

ALTER TABLE exam_result ADD COLUMN scored_attempt_revision BIGINT;
