CREATE TABLE IF NOT EXISTS case_review (
 case_id bigint PRIMARY KEY REFERENCES cases(id) ON DELETE CASCADE,
 decision varchar(20) NOT NULL,
 return_reasons jsonb NOT NULL DEFAULT '[]'::jsonb,
 comments text NOT NULL DEFAULT '',
 reviewed_by varchar(100) NOT NULL,
 reviewed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
