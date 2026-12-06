CREATE TABLE learning_test (
  id VARCHAR(36) PRIMARY KEY,
  org_id VARCHAR(36) NOT NULL,
  owner_id VARCHAR(36) NOT NULL,
  account_id VARCHAR(36) NOT NULL,
  title VARCHAR(200) NOT NULL,
  settings_json TEXT NOT NULL,
  selection_json LONGTEXT NOT NULL,
  first_picks_json LONGTEXT,
  attempts_started INTEGER NOT NULL DEFAULT 0,
  latest_run_id VARCHAR(36),
  CONSTRAINT learning_test_owner FOREIGN KEY (org_id,owner_id) REFERENCES org_member(org_id,id),
  CONSTRAINT learning_test_account FOREIGN KEY (account_id) REFERENCES account(id)
);
CREATE INDEX learning_test_directory ON learning_test(org_id,account_id,owner_id,id);

ALTER TABLE learning_run ADD COLUMN test_id VARCHAR(36);
ALTER TABLE learning_run ADD COLUMN answer_deadline TIMESTAMP NULL;
ALTER TABLE learning_run ADD COLUMN frozen_items_json LONGTEXT;
ALTER TABLE learning_run ADD COLUMN saved_answers_json LONGTEXT;
ALTER TABLE learning_run ADD COLUMN feedback_at TIMESTAMP NULL;
ALTER TABLE learning_run ADD CONSTRAINT learning_run_test FOREIGN KEY (test_id) REFERENCES learning_test(id);
CREATE INDEX learning_run_due ON learning_run(answer_deadline,submitted_revision,id);
