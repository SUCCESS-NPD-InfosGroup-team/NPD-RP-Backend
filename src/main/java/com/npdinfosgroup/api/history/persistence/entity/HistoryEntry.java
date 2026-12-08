package com.npdinfosgroup.api.history.persistence.entity;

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
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "history_entry")
@Getter
@Setter
@NoArgsConstructor
public class HistoryEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private HistoryEntryType type;

	@Column(name = "event_date", nullable = false)
	private LocalDate eventDate;

	@Column(length = 150)
	private String title;

	@Column(columnDefinition = "text")
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "evaluation_kind", length = 20)
	private EvaluationKind evaluationKind;

	@Column(name = "talent_review_id")
	private Short talentReviewId;

	private Short rating;

	@Column(name = "feedback_source", length = 150)
	private String feedbackSource;

	@Enumerated(EnumType.STRING)
	@Column(name = "incident_type", length = 20)
	private IncidentType incidentType;

	@Enumerated(EnumType.STRING)
	@Column(name = "incident_severity", length = 10)
	private IncidentSeverity incidentSeverity;

	@Column(name = "initial_role")
	private Boolean initialRole;

	@Column(name = "previous_role", length = 150)
	private String previousRole;

	@Column(name = "new_role", length = 150)
	private String newRole;

	@Column(name = "previous_level")
	private Short previousLevel;

	@Column(name = "new_level")
	private Short newLevel;

	@Column(name = "client_name", length = 150)
	private String clientName;

	@Column(name = "project_name", length = 150)
	private String projectName;

	@Column(name = "created_by", nullable = false, length = 150)
	private String createdBy;

	@Generated(event = EventType.INSERT)
	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

}
