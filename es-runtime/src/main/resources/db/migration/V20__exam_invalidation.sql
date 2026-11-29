ALTER TABLE exam_activity ADD COLUMN invalidation_reason VARCHAR(2000);
ALTER TABLE exam_activity ADD CONSTRAINT exam_invalidation_requires_publication
 CHECK (invalidation_reason IS NULL OR state = 'PUBLISHED');
