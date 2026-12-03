package com.npdinfosgroup.api.notifications.persistence.entity;

import java.io.Serializable;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class JobRunId implements Serializable {

	@Column(name = "job_name", nullable = false, length = 60)
	private String jobName;

	@Column(name = "run_date", nullable = false)
	private LocalDate runDate;

}
