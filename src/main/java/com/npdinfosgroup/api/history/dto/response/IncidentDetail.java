package com.npdinfosgroup.api.history.dto.response;

import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import io.swagger.v3.oas.annotations.media.Schema;

public record IncidentDetail(
		@Schema(description = "ATTENDANCE = Asistencia, CONDUCT = Conducta, WORK_QUALITY = Calidad del trabajo, OTHER = Otro (explicado en la descripción)") IncidentType type,
		@Schema(description = "LOW = Baja, MEDIUM = Media, HIGH = Alta") IncidentSeverity severity) {
}
