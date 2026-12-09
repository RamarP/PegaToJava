ALTER TABLE app_users ADD COLUMN IF NOT EXISTS representative_type varchar(3);
CREATE TABLE IF NOT EXISTS representative_coverage (
 username varchar(100) NOT NULL REFERENCES app_users(username) ON DELETE CASCADE,
 value varchar(100) NOT NULL,
 PRIMARY KEY (username, value)
);
