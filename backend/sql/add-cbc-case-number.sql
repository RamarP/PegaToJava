CREATE SEQUENCE IF NOT EXISTS cbc_case_number_seq START WITH 1;
ALTER TABLE cases ADD COLUMN IF NOT EXISTS cbc_number bigint;
UPDATE cases SET cbc_number = nextval('cbc_case_number_seq') WHERE client_id IS NOT NULL AND cbc_number IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_cases_cbc_number ON cases (cbc_number) WHERE cbc_number IS NOT NULL;
