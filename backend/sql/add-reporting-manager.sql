ALTER TABLE app_users ADD COLUMN IF NOT EXISTS manager_username varchar(100);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_app_users_manager' AND conrelid = 'app_users'::regclass) THEN
    ALTER TABLE app_users ADD CONSTRAINT fk_app_users_manager FOREIGN KEY (manager_username) REFERENCES app_users(username);
  END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_app_users_manager ON app_users (manager_username);
