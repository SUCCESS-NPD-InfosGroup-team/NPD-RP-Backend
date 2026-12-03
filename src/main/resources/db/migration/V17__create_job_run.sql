-- Run record of the scheduled jobs (SCRUM-27, docs/specs/SCRUM-27/design.md Decision 3): one row per job
-- and day, so a day already claimed is not run again, even after a restart or with two instances.
CREATE TABLE job_run (
    job_name    varchar(60) NOT NULL,
    run_date    date        NOT NULL,
    started_at  timestamptz NOT NULL,
    finished_at timestamptz,
    notices     integer,
    CONSTRAINT job_run_pk PRIMARY KEY (job_name, run_date)
);

COMMENT ON TABLE job_run IS 'Days already run by each scheduled job, e.g. daily-notices';
COMMENT ON COLUMN job_run.notices IS 'Notices recorded by the run, written when it finishes';
