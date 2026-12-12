-- Monthly hires and departures report (SCRUM-265, docs/specs/SCRUM-265/design.md, Data model): one row per
-- month, the collaborators it counted and its movements. The rows keep the names as text, so a generated
-- report never changes when the data is edited later. A month without a row is "not generated yet".

CREATE TABLE monthly_report (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    period          date        NOT NULL,
    status          varchar(20) NOT NULL CHECK (status IN ('GENERATED', 'FAILED')),
    generated_at    timestamptz,
    first_report    boolean     NOT NULL DEFAULT false,
    total           integer,
    hire_count      integer,
    departure_count integer,
    attempts        integer     NOT NULL DEFAULT 0,
    last_attempt_at timestamptz NOT NULL,
    failure_reason  text,
    version         integer     NOT NULL DEFAULT 0,
    CONSTRAINT monthly_report_period_uk UNIQUE (period),
    CONSTRAINT monthly_report_first_day CHECK (extract(day FROM period) = 1),
    CONSTRAINT monthly_report_generated_figures CHECK (status <> 'GENERATED' OR (generated_at IS NOT NULL
        AND total IS NOT NULL AND hire_count IS NOT NULL AND departure_count IS NOT NULL))
);

CREATE TABLE monthly_report_member (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id       bigint       NOT NULL REFERENCES monthly_report (id) ON DELETE CASCADE,
    employee_id     bigint       NOT NULL,
    employee_number varchar(20)  NOT NULL,
    full_name       varchar(150) NOT NULL,
    client_name     varchar(150),
    project_name    varchar(150),
    npd_lead_name   varchar(150),
    CONSTRAINT monthly_report_member_uk UNIQUE (report_id, employee_id)
);

CREATE TABLE monthly_report_movement (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id          bigint       NOT NULL REFERENCES monthly_report (id) ON DELETE CASCADE,
    type               varchar(20)  NOT NULL CHECK (type IN ('HIRE', 'DEPARTURE')),
    reason             varchar(30)  NOT NULL CHECK (reason IN ('NEW_IN_REPORT', 'REMOVED_FROM_PROJECT',
                                                              'PROJECT_DEACTIVATED', 'TERMINATED')),
    termination_reason varchar(150),
    movement_date      date         NOT NULL,
    employee_id        bigint       NOT NULL,
    employee_number    varchar(20)  NOT NULL,
    full_name          varchar(150) NOT NULL,
    client_name        varchar(150),
    project_name       varchar(150),
    npd_lead_name      varchar(150)
);

CREATE INDEX monthly_report_movement_page_idx ON monthly_report_movement (report_id, movement_date, full_name);

COMMENT ON TABLE monthly_report IS 'Monthly hires and departures report, one row per month (HE-06)';
COMMENT ON COLUMN monthly_report.period IS 'First day of the month the report counts';
COMMENT ON COLUMN monthly_report.generated_at IS 'When it was generated; before the month closed only by the dev-mode run';
COMMENT ON COLUMN monthly_report.first_report IS 'No earlier generated report to compare with, so it has no hires';
COMMENT ON COLUMN monthly_report.total IS 'Collaborators with a project at the close of the month';
COMMENT ON COLUMN monthly_report.failure_reason IS 'Error of the last failed attempt; never shown to users';
COMMENT ON TABLE monthly_report_member IS 'Collaborators counted in a report, as they were then';
COMMENT ON TABLE monthly_report_movement IS 'Hires and departures of a report, the rows of its table';
COMMENT ON COLUMN monthly_report_movement.termination_reason IS 'Termination reason of a departure to Baja';
COMMENT ON COLUMN monthly_report_movement.npd_lead_name IS 'NPD lead of the hire, or the one a departure left';
