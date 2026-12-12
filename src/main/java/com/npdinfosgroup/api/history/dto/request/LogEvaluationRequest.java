package com.npdinfosgroup.api.history.dto.request;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonAlias;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Evaluación que reportó el líder NPD. Sin fecha ni tipo: se registra con la de hoy, y el "
		+ "sistema decide si es de periodo de prueba o adicional")
public record LogEvaluationRequest(
		@Schema(description = "Resultado de Talent Review, obligatorio: el id de un valor activo de "
				+ "GET /api/v1/planner/catalogs/talent-reviews", example = "2") Short talentReviewId,
		@Schema(description = "Calificación, obligatoria: un número entero de 1 a 5", example = "4") BigDecimal rating,
		@JsonAlias("description") @Schema(description = "Comentario, opcional, hasta 200 caracteres. También se "
				+ "acepta como `description`, el nombre con el que la entrada lo devuelve",
				example = "Se adaptó rápido al equipo y ya ejecuta las pruebas de regresión sin apoyo.") String comment,
		@Schema(description = "Quién dio la retroalimentación, opcional, hasta 50 caracteres",
				example = "Coordinación de QA · Tigo") String feedbackSource) {
}
