-- Run once against an existing case_import database before starting the updated app.
ALTER TABLE cases ADD COLUMN IF NOT EXISTS case_uuid uuid;
UPDATE cases SET case_uuid = gen_random_uuid() WHERE case_uuid IS NULL;
ALTER TABLE cases ALTER COLUMN case_uuid SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_cases_case_uuid ON cases (case_uuid);
