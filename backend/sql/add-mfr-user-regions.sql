CREATE TABLE IF NOT EXISTS mfr_user_region (
 username varchar(100) NOT NULL REFERENCES app_users(username) ON DELETE CASCADE,
 region varchar(100) NOT NULL REFERENCES mfr_region_catalog(name),
 PRIMARY KEY(username, region)
);
INSERT INTO mfr_user_region(username, region)
SELECT u.username, c.name FROM app_users u JOIN mfr_region_catalog c ON lower(c.name) = lower(trim(u.mfr_region))
WHERE u.mfr_adviser_type = 'FP' AND u.mfr_region IS NOT NULL
ON CONFLICT DO NOTHING;
