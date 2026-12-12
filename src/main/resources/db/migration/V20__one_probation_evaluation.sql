-- At most one probation evaluation per collaborator (SCRUM-249 design decision 3): the guard when two
-- administrators log the first evaluation of the same person at the same moment
CREATE UNIQUE INDEX history_entry_one_probation
    ON history_entry (employee_id)
    WHERE evaluation_kind = 'PROBATION';
