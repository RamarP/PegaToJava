-- Existing regional managers keep their current accounts; classification is set when edited.
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS manager_type varchar(3);
CREATE TABLE IF NOT EXISTS manager_coverage (
 username varchar(100) NOT NULL REFERENCES app_users(username) ON DELETE CASCADE,
 value varchar(100) NOT NULL,
 PRIMARY KEY(username, value)
);
