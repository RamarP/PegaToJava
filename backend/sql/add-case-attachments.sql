CREATE TABLE IF NOT EXISTS case_attachments (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 case_id bigint NOT NULL REFERENCES cases(id) ON DELETE CASCADE,
 filename varchar(255) NOT NULL,
 content bytea NOT NULL,
 size_bytes bigint NOT NULL,
 uploaded_by varchar(100) NOT NULL,
 uploaded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS idx_case_attachments_case ON case_attachments(case_id, id);
