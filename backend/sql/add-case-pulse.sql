CREATE TABLE IF NOT EXISTS case_pulse_note (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 case_id bigint NOT NULL REFERENCES cases(id) ON DELETE CASCADE,
 note text NOT NULL,
 author varchar(100) NOT NULL,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS idx_case_pulse_note_case ON case_pulse_note(case_id, created_at, id);
