package com.npdinfosgroup.api.planner.dto.response;

import java.time.LocalDate;

public record ProbationEndingResource(long id, String employeeCode, String fullName, String clientName,
		String projectName, String leaderName, LocalDate probationEndDate) {
}
