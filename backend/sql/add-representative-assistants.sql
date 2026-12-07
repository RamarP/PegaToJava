CREATE TABLE IF NOT EXISTS representative_assistants (
  representative_username varchar(100) NOT NULL REFERENCES app_users(username) ON DELETE CASCADE,
  assistant_username varchar(100) NOT NULL REFERENCES app_users(username) ON DELETE CASCADE,
  PRIMARY KEY (representative_username, assistant_username)
);
