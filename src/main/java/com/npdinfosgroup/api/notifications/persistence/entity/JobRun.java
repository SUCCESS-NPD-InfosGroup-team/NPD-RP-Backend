package com.npdinfosgroup.api.notifications.persistence.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "job_run")
@Getter
@Setter
public class JobRun implements Persistable<JobRunId> {

	@EmbeddedId
	private JobRunId id;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Column
	private Integer notices;

	// The id is assigned (job and day): without this, save() would merge into an existing day instead of
	// failing on job_run_pk, and two runs could claim the same day (SCRUM-27 design, Decision 3)
	@Transient
	private boolean isNew = true;

	@Override
	public boolean isNew() {
		return isNew;
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		isNew = false;
	}

}
