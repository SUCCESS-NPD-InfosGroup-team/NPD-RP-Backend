package com.npdinfosgroup.api.reports.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Colaborador del movimiento, como estaba al generar el reporte")
public record MovementEmployeeResponse(
		@Schema(description = "Id del recurso", example = "902") long id,
		@Schema(description = "N° de empleado", example = "902") String employeeNumber,
		@Schema(description = "Nombre", example = "Martín Solano") String name) {
}
