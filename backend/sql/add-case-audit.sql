CREATE TABLE IF NOT EXISTS case_audit (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 case_id bigint NOT NULL REFERENCES cases(id) ON DELETE CASCADE,
 performed_by varchar(150) NOT NULL,
 performed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 description text NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_case_audit_case_time ON case_audit(case_id, performed_at DESC, id DESC);
CREATE OR REPLACE FUNCTION record_case_audit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE actor text; detail text;
BEGIN
 actor := COALESCE(NULLIF(current_setting('app.audit_actor', true), ''), 'System: CSV import');
 IF TG_OP = 'INSERT' THEN
   detail := CASE WHEN NEW.client_id IS NULL THEN 'Case created from CSV' ELSE 'Case created from API event' END;
   IF NEW.assigned_username IS NOT NULL THEN detail := detail || '; assigned to ' || NEW.assigned_username; END IF;
 ELSE
   IF NEW.status IS DISTINCT FROM OLD.status THEN
     detail := CASE WHEN actor = 'System' AND OLD.status = 'Open-Draft' AND NEW.status = 'Pending Review' THEN 'SLA reached; status changed to Pending Review' ELSE 'Status changed from ' || OLD.status || ' to ' || NEW.status END;
   ELSIF NEW.assigned_username IS DISTINCT FROM OLD.assigned_username THEN
     detail := 'Assigned user changed from ' || COALESCE(OLD.assigned_username, 'Unassigned') || ' to ' || COALESCE(NEW.assigned_username, 'Unassigned');
     IF NEW.event_payload IS DISTINCT FROM OLD.event_payload THEN detail := detail || '; case details updated from API event'; END IF;
   ELSIF NEW.event_payload IS DISTINCT FROM OLD.event_payload THEN detail := 'Case details updated from API event';
   ELSIF (NEW.first_name, NEW.last_name, NEW.dob) IS DISTINCT FROM (OLD.first_name, OLD.last_name, OLD.dob) THEN detail := 'Case details updated from CSV';
   ELSE RETURN NEW;
   END IF;
 END IF;
 INSERT INTO case_audit(case_id, performed_by, description) VALUES (NEW.id, actor, detail);
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_case_audit ON cases;
CREATE TRIGGER trg_case_audit AFTER INSERT OR UPDATE ON cases FOR EACH ROW EXECUTE FUNCTION record_case_audit();
