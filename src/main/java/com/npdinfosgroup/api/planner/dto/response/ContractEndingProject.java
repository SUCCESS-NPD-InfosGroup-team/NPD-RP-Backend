package com.npdinfosgroup.api.planner.dto.response;

import java.time.LocalDate;

public record ContractEndingProject(long id, String clientName, String projectName, LocalDate contractEndDate,
		long teamSize) {
}
