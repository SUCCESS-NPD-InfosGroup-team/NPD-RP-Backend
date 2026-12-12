package com.npdinfosgroup.api.planner.dto.response;

import java.time.LocalDate;

public record AssignmentEndingResource(long id, String employeeCode, String fullName, long clientId,
		String clientName, long projectId, String projectName, String leaderName, LocalDate endDate) {
}
