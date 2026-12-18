-- Optional for existing users; no values are inferred from the existing RD/BCO classification.
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS email varchar(254);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS mfr_code varchar(100);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS mfr_adviser_type varchar(2);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS mfr_region varchar(100);
