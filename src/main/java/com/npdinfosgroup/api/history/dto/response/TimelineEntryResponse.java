package com.npdinfosgroup.api.history.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Entrada del historial. Solo trae el detalle de su tipo; los otros dos son null")
public record TimelineEntryResponse(long id, HistoryEntryType type,
		@Schema(description = "Día del evento") LocalDate date,
		@Schema(description = "Título de un reconocimiento o incidente; null en evaluaciones y cambios de rol") String title,
		String description,
		@Schema(description = "Usuario que la registró; «system» si es automática", example = "mperez") String loggedBy,
		@Schema(description = "Cuándo se registró") Instant loggedAt,
		@Schema(description = "Solo en EVALUATION") EvaluationDetail evaluation,
		@Schema(description = "Solo en INCIDENT") IncidentDetail incident,
		@Schema(description = "Solo en ROLE_CHANGE") RoleChangeDetail roleChange) {
}
