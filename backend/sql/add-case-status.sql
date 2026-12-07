-- Run once against an existing database before starting the updated application.
ALTER TABLE cases ADD COLUMN IF NOT EXISTS status varchar(30) DEFAULT 'NEW';
UPDATE cases SET status = 'NEW' WHERE status IS NULL;
ALTER TABLE cases ALTER COLUMN status SET DEFAULT 'NEW';
ALTER TABLE cases ALTER COLUMN status SET NOT NULL;
