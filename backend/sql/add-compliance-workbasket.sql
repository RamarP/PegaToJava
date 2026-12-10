ALTER TABLE cases ADD COLUMN IF NOT EXISTS workbasket varchar(100);
CREATE INDEX IF NOT EXISTS idx_cases_compliance_workbasket ON cases(created_at, id) WHERE workbasket = 'Compliance Approval' AND status = 'Pending-Deficiency';
CREATE TABLE IF NOT EXISTS compliance_decision (
 case_id bigint PRIMARY KEY REFERENCES cases(id) ON DELETE CASCADE,
 decision varchar(20) NOT NULL,
 comments text NOT NULL DEFAULT '',
 decided_by varchar(100) NOT NULL,
 decided_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
