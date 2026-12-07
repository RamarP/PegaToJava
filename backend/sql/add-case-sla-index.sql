-- Run outside a transaction; install the updated add-case-audit.sql trigger as well.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_cases_open_draft_sla
    ON cases (id, created_at) WHERE status = 'Open-Draft' AND client_id IS NOT NULL;
