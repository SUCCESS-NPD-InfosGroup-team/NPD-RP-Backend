package com.npdinfosgroup.api.history.dto.response;

import java.time.LocalDate;

import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Panel «Resumen» del historial: todo el historial, sin filtros. El riesgo de rotación (IA) no viene: el frontend muestra «Próximamente»")
public record TimelineSummaryResponse(ProbationEvaluation probationEvaluation,
		@Schema(description = "null sin evaluaciones") LastEvaluation lastEvaluation, EvaluationTotals evaluations,
		Recognitions recognitions, Incidents incidents, CurrentRole currentRole) {

	@Schema(description = "Evaluación de periodo de prueba, obligatoria a los 3 meses")
	public record ProbationEvaluation(@Schema(description = "false = pendiente") boolean done,
			@Schema(description = "Día 90 desde la fecha de inicio de contrato") LocalDate dueDate,
			@Schema(description = "null si está pendiente") LocalDate date,
			@Schema(description = "null si está pendiente") IdName talentReview) {
	}

	public record LastEvaluation(LocalDate date, EvaluationKind kind, IdName talentReview,
			@Schema(example = "4") int rating) {
	}

	public record EvaluationTotals(@Schema(example = "3") long total, @Schema(example = "1") long probation,
			@Schema(example = "2") long additional) {
	}

	public record Recognitions(@Schema(example = "2") long total,
			@Schema(description = "null sin reconocimientos") LocalDate lastDate) {
	}

	public record Incidents(@Schema(example = "1") long total,
			@Schema(description = "null sin incidentes") LocalDate lastDate,
			@Schema(description = "Severidad del último incidente; null sin incidentes") IncidentSeverity lastSeverity) {
	}

	@Schema(description = "Rol y nivel de hoy (del registro del recurso) y desde cuándo (último cambio de rol)")
	public record CurrentRole(@Schema(description = "Rol en el cliente; null sin rol", example = "QA Funcional") String role,
			@Schema(example = "3") Short level,
			@Schema(description = "Día del último cambio de rol; null sin entradas de rol") LocalDate since,
			@Schema(description = "null si el último es el rol inicial") String previousRole,
			@Schema(description = "null si el último es el rol inicial", example = "2") Short previousLevel) {
	}

}
