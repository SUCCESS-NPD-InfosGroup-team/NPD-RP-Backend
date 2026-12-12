package com.npdinfosgroup.api.history.dto.request;

import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;

public record ValidIncident(long employeeId, String title, IncidentType type, IncidentSeverity severity,
		String description, String actor) {
}
