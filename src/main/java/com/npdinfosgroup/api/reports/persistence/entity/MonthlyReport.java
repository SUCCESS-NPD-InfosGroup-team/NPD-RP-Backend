package com.npdinfosgroup.api.reports.persistence.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "monthly_report")
@Getter
@Setter
public class MonthlyReport {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private LocalDate period;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MonthlyReportStatus status;

	@Column(name = "generated_at")
	private Instant generatedAt;

	@Column(name = "first_report", nullable = false)
	private boolean firstReport;

	private Integer total;

	@Column(name = "hire_count")
	private Integer hireCount;

	@Column(name = "departure_count")
	private Integer departureCount;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "last_attempt_at", nullable = false)
	private Instant lastAttemptAt;

	@Column(name = "failure_reason", columnDefinition = "text")
	private String failureReason;

	@Version
	@Column(nullable = false)
	private Integer version;

}
