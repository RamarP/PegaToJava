ALTER TABLE app_users ADD COLUMN IF NOT EXISTS fpc_reviewer boolean NOT NULL DEFAULT false;
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS reviewer_type varchar(10);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS bco_work_pool varchar(100);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS administrative_work_pool varchar(100);
