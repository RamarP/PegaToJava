-- Region catalogue for onboarding Financial Planners.
CREATE TABLE IF NOT EXISTS mfr_region_catalog (name varchar(100) PRIMARY KEY);
CREATE UNIQUE INDEX IF NOT EXISTS idx_mfr_region_catalog_name_ci ON mfr_region_catalog (lower(name));
-- Preserve existing region values as choices without changing existing users.
INSERT INTO mfr_region_catalog(name)
SELECT DISTINCT ON (lower(trim(value))) trim(value) FROM representative_coverage rc
JOIN app_users u ON u.username = rc.username
WHERE u.representative_type = 'RD' AND trim(value) <> ''
ORDER BY lower(trim(value)), trim(value)
ON CONFLICT DO NOTHING;
INSERT INTO mfr_region_catalog(name)
SELECT DISTINCT ON (lower(trim(mfr_region))) trim(mfr_region) FROM app_users
WHERE mfr_region IS NOT NULL AND trim(mfr_region) <> ''
ORDER BY lower(trim(mfr_region)), trim(mfr_region)
ON CONFLICT DO NOTHING;
