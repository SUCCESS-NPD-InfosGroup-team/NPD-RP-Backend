package com.npdinfosgroup.api.history.dto.response;

import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import io.swagger.v3.oas.annotations.media.Schema;

public record EvaluationDetail(
		@Schema(description = "PROBATION = de periodo de prueba (obligatoria a los 3 meses); ADDITIONAL = adicional") EvaluationKind kind,
		@Schema(description = "Resultado de Talent Review") IdName talentReview,
		@Schema(description = "Calificación de 1 a 5", example = "4") int rating,
		@Schema(description = "Quién dio la retroalimentación", example = "Gerencia de QA · Caja de Ahorros") String feedbackSource) {
}
