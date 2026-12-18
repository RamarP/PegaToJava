CREATE TABLE IF NOT EXISTS user_administration_audit (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 performed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 actor varchar(100) NOT NULL,
 action varchar(10) NOT NULL CHECK (action IN ('CREATE', 'UPDATE', 'DELETE')),
 target_username varchar(100) NOT NULL,
 details jsonb NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_user_administration_audit_recent ON user_administration_audit (performed_at DESC, id DESC);
