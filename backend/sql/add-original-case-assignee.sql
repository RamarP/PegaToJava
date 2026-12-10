-- Creation audit records identify the initial assignee; older cases without that history remain unset.
ALTER TABLE cases ADD COLUMN IF NOT EXISTS original_assigned_username varchar(100);
UPDATE cases c SET original_assigned_username = substring(a.description from '; assigned to (.*)$')
FROM case_audit a
WHERE c.client_id IS NOT NULL AND c.original_assigned_username IS NULL AND a.case_id = c.id
  AND a.description LIKE 'Case created from API event; assigned to %'
  AND EXISTS (SELECT 1 FROM app_users u WHERE u.username = substring(a.description from '; assigned to (.*)$'));
