-- Notifications log of the e-mail notices (SCRUM-27, docs/specs/SCRUM-27/design.md Decision 2). Also
-- covers SCRUM-195 ("Migrations for notifications and due-dates tables").

-- One row per notice: what it is about, its end date and its step, to whom it went and how its delivery
-- went. The unique key is the guarantee that a notice is never e-mailed twice (spec CA-02).
CREATE TABLE notice (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type        varchar(40)   NOT NULL
        CHECK (type IN ('CLIENT_CONTRACT_END', 'PROBATION_END', 'ASSIGNMENT_END')),
    subject_key varchar(80)   NOT NULL,
    due_date    date          NOT NULL,
    step        integer       NOT NULL CHECK (step > 0),
    recipients  varchar(2000) NOT NULL,
    cc          varchar(2000),
    subject     varchar(200)  NOT NULL,
    html        text          NOT NULL,
    text_body   text          NOT NULL,
    attachments varchar(500),
    status      varchar(20)   NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts    integer       NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error  varchar(500),
    created_at  timestamptz   NOT NULL,
    sent_at     timestamptz,
    version     integer       NOT NULL DEFAULT 0,
    CONSTRAINT notice_uk UNIQUE (type, subject_key, due_date, step),
    CONSTRAINT notice_sent_at_ck CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);

-- The retry reads only the pending notices, oldest first
CREATE INDEX notice_pending_ix ON notice (created_at) WHERE status = 'PENDING';

COMMENT ON TABLE notice IS 'E-mail notices of HE-04: one row per notice, never sent twice (notice_uk)';
COMMENT ON COLUMN notice.subject_key IS 'What the notice is about, e.g. project:12, employee:45, client:3';
COMMENT ON COLUMN notice.step IS 'Position of the notice for its end date (1 = first), not the days before it';
COMMENT ON COLUMN notice.recipients IS 'Addresses of "to", comma separated';
COMMENT ON COLUMN notice.html IS 'Rendered once, so a retry sends exactly the same e-mail';
COMMENT ON COLUMN notice.attachments IS 'Classpath names under mail/attachments/, comma separated';
COMMENT ON COLUMN notice.version IS 'Optimistic locking: two deliveries of the same notice never both save';
