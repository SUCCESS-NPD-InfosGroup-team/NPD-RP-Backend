package com.npdinfosgroup.api.planner.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Registro completo de un recurso")
public record ResourceResponse(long id, String employeeNumber, String name, String email, IdName jobTitle,
		IdName position, Short level, IdName businessUnit, IdName workMode, IdName gender, IdName talentReview,
		LocalDate hireDate,
		@Schema(description = "En periodo de prueba") boolean onProbation,
		@Schema(description = "Día 90 desde la fecha de inicio de contrato") LocalDate probationEndDate,
		@Schema(description = "Mes de vacaciones (1-12), calculado cada año", example = "5") Short vacationMonth,
		CodeLabel status,
		@Schema(description = "Marcado como líder NPD: se puede elegir en «Líder NPD»") boolean npdLead,
		@Schema(description = "Colaboradores que lo tienen como líder NPD, sin contar los de Baja", example = "6") long collaborators,
		@Schema(description = "Calculada: ASIGNADO, PENDIENTE_CONFIRMACION, SIN_PROYECTO o LIDER_NPD (líder NPD sin proyecto)") CodeLabel situation,
		@Schema(description = "null = Sin proyecto") AssignmentResponse assignment,
		@Schema(description = "Solo con Estado = BAJA") TerminationResponse termination,
		@Schema(description = "Campos con un valor «No especificado» importado que hay que corregir") List<String> fieldsToFix,
		int version, Instant updatedAt,
		@Schema(description = "Usuario del último cambio hecho por la API; null si viene del import") String updatedBy) {
}
