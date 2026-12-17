-- Retain the file header and all detail fields in their original order.
ALTER TABLE kyc_import_record ADD COLUMN IF NOT EXISTS file_header_fields jsonb;
ALTER TABLE kyc_import_record ADD COLUMN IF NOT EXISTS detail_fields jsonb;
