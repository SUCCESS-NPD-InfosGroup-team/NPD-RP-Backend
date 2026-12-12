package com.npdinfosgroup.api.history.dto.request;

public record LogIncidentCommand(long employeeId, String title, String type, String severity, String description,
		String actor) {
}
