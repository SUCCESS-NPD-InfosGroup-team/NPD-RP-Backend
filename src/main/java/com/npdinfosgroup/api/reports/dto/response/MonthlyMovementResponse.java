package com.npdinfosgroup.api.reports.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una fila de la tabla «Movimientos del mes»")
public record MonthlyMovementResponse(
		@Schema(description = "Fecha del movimiento", example = "2026-09-11") LocalDate date,
		@Schema(description = "`HIRE` (Alta) o `DEPARTURE` (Baja)", example = "DEPARTURE") String type,
		@Schema(description = "Motivo") MovementReasonResponse reason,
		@Schema(description = "Colaborador") MovementEmployeeResponse employee,
		@Schema(description = "Cliente; en una baja, el que dejó", example = "TIGO") String client,
		@Schema(description = "Proyecto; en una baja, el que dejó", example = "Tigo") String project,
		@Schema(description = "Líder NPD; en una baja, el que tenía", example = "Abdiel Pinzón") String npdLead) {
}
