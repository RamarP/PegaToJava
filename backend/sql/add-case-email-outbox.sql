CREATE TABLE IF NOT EXISTS case_email_outbox (
 case_id bigint PRIMARY KEY REFERENCES cases(id) ON DELETE CASCADE,
 case_number text NOT NULL,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 sent_at timestamptz
);
CREATE INDEX IF NOT EXISTS idx_case_email_outbox_pending ON case_email_outbox(created_at, case_id) WHERE sent_at IS NULL;
CREATE OR REPLACE FUNCTION queue_case_creation_email() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO case_email_outbox(case_id, case_number)
 VALUES (NEW.id, CASE WHEN NEW.cbc_number IS NULL THEN 'KYC-' || NEW.id ELSE 'CBC-' || NEW.cbc_number END);
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_case_creation_email ON cases;
CREATE TRIGGER trg_case_creation_email AFTER INSERT ON cases FOR EACH ROW EXECUTE FUNCTION queue_case_creation_email();
