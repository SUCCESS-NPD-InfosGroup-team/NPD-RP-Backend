package com.npdinfosgroup.api.history.dto.response;

import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import io.swagger.v3.oas.annotations.media.Schema;

public record IncidentDetail(@Schema(description = "Tipo, texto libre", example = "Asistencia") String type,
		@Schema(description = "LOW = Baja, MEDIUM = Media, HIGH = Alta") IncidentSeverity severity) {
}
