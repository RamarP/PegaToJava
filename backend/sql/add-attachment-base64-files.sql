ALTER TABLE case_attachments ALTER COLUMN content DROP NOT NULL;
ALTER TABLE case_attachments ADD COLUMN IF NOT EXISTS storage_key uuid;
CREATE UNIQUE INDEX IF NOT EXISTS idx_case_attachments_storage_key ON case_attachments(storage_key) WHERE storage_key IS NOT NULL;
