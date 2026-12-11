package com.npdinfosgroup.api.reports.persistence.entity;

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
import lombok.Setter;

@Entity
@Table(name = "monthly_report_movement")
@Getter
@Setter
public class MonthlyReportMovement {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "report_id", nullable = false)
	private Long reportId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MovementType type;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private MovementReason reason;

	@Column(name = "termination_reason", length = 150)
	private String terminationReason;

	@Column(name = "movement_date", nullable = false)
	private LocalDate movementDate;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	@Column(name = "employee_number", nullable = false, length = 20)
	private String employeeNumber;

	@Column(name = "full_name", nullable = false, length = 150)
	private String fullName;

	@Column(name = "client_name", length = 150)
	private String clientName;

	@Column(name = "project_name", length = 150)
	private String projectName;

	@Column(name = "npd_lead_name", length = 150)
	private String npdLeadName;

}
