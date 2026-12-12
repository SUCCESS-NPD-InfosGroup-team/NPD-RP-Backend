package com.npdinfosgroup.api.notifications.persistence.repository;

import com.npdinfosgroup.api.notifications.persistence.entity.JobRun;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRunId;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Days already run by each scheduled job (SCRUM-27 design, Decision 3).
 */
public interface JobRunRepository extends JpaRepository<JobRun, JobRunId> {

}
