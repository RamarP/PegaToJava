ALTER TABLE cases ALTER COLUMN dob DROP NOT NULL;
ALTER TABLE cases ADD COLUMN IF NOT EXISTS client_id varchar(100);
ALTER TABLE cases ADD COLUMN IF NOT EXISTS assigned_username varchar(100);
ALTER TABLE cases ADD COLUMN IF NOT EXISTS event_payload jsonb;
CREATE INDEX IF NOT EXISTS idx_cases_assigned_username ON cases (assigned_username);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_cases_assigned_user' AND conrelid = 'cases'::regclass) THEN
    ALTER TABLE cases ADD CONSTRAINT fk_cases_assigned_user FOREIGN KEY (assigned_username) REFERENCES app_users(username);
  END IF;
END $$;
