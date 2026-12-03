-- History of a collaborator (SCRUM-254, docs/specs/SCRUM-254/design.md Decisions 1 and 2): evaluations,
-- recognitions, incidents and role changes in one table, so the timeline filters, orders, pages and
-- counts them with one query. Each type has its own nullable columns, and a CHECK per type refuses a row
-- that misses what its card needs.

CREATE TABLE history_entry (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- The history goes with the employee when the employee is deleted (SCRUM-216)
    employee_id       bigint       NOT NULL REFERENCES employee (id) ON DELETE CASCADE,
    type              varchar(20)  NOT NULL
                      CHECK (type IN ('EVALUATION', 'RECOGNITION', 'INCIDENT', 'ROLE_CHANGE')),
    event_date        date         NOT NULL,
    title             varchar(150),
    description       text,

    -- EVALUATION
    evaluation_kind   varchar(20)  CHECK (evaluation_kind IN ('PROBATION', 'ADDITIONAL')),
    talent_review_id  smallint     REFERENCES talent_review (id),
    rating            smallint     CHECK (rating BETWEEN 1 AND 5),
    feedback_source   varchar(150),

    -- INCIDENT
    incident_type     varchar(100),
    incident_severity varchar(10)  CHECK (incident_severity IN ('LOW', 'MEDIUM', 'HIGH')),

    -- ROLE_CHANGE: names as text, as they were when the role changed (SCRUM-62 RQ-13)
    initial_role      boolean,
    previous_role     varchar(150),
    new_role          varchar(150),
    previous_level    smallint,
    new_level         smallint,
    client_name       varchar(150),
    project_name      varchar(150),

    created_by        varchar(150) NOT NULL,
    created_at        timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT history_entry_evaluation CHECK (type <> 'EVALUATION'
        OR (evaluation_kind IS NOT NULL AND talent_review_id IS NOT NULL AND rating IS NOT NULL)),
    CONSTRAINT history_entry_recognition CHECK (type <> 'RECOGNITION'
        OR (title IS NOT NULL AND description IS NOT NULL)),
    CONSTRAINT history_entry_incident CHECK (type <> 'INCIDENT'
        OR (title IS NOT NULL AND incident_severity IS NOT NULL)),
    CONSTRAINT history_entry_role_change CHECK (type <> 'ROLE_CHANGE' OR initial_role IS NOT NULL)
);

-- The timeline of one person, newest first
CREATE INDEX history_entry_timeline_idx ON history_entry (employee_id, event_date DESC, id DESC);

COMMENT ON TABLE history_entry IS 'History of a collaborator for the timeline (HU-05): one row per evaluation, recognition, incident or role change';
COMMENT ON COLUMN history_entry.event_date IS 'Day the event happened, not the day it was logged (created_at)';
COMMENT ON COLUMN history_entry.title IS 'Title of a recognition or incident; evaluations and role changes have none';
COMMENT ON COLUMN history_entry.initial_role IS 'ROLE_CHANGE only: true for the role at hire ("Rol inicial"), which has no previous values';
COMMENT ON COLUMN history_entry.client_name IS 'ROLE_CHANGE only: client of the person when the role changed, as text';
COMMENT ON COLUMN history_entry.project_name IS 'ROLE_CHANGE only: project of the person when the role changed, as text';
COMMENT ON COLUMN history_entry.created_by IS 'preferred_username of who logged it, as audit_log.actor; system for automatic rows';

-- "Rol inicial" of every employee that already exists, dated on the hire date, with the role, level,
-- client and project they have today. SCRUM-62 creates it for the employees registered from then on.
INSERT INTO history_entry (employee_id, type, event_date, initial_role, new_role, new_level,
                           client_name, project_name, created_by)
SELECT e.id, 'ROLE_CHANGE', e.hire_date, true, cr.name, e.level, c.name, p.name, 'system'
FROM employee e
LEFT JOIN client_role cr ON cr.id = e.client_role_id
LEFT JOIN project p      ON p.id = e.project_id
LEFT JOIN client c       ON c.id = p.client_id;
