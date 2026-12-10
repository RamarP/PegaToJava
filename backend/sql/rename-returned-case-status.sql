-- Update cases returned by the initial review under the previous status name.
UPDATE cases c SET status = 'Open-Need Info'
WHERE c.status = 'Pending-Review' AND c.client_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM case_review r WHERE r.case_id = c.id AND r.decision = 'REJECTED');
