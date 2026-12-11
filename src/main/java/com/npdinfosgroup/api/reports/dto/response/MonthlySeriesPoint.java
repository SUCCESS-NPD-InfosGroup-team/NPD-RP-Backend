package com.npdinfosgroup.api.reports.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Altas y bajas de un mes del gráfico de 12 meses")
public record MonthlySeriesPoint(
		@Schema(description = "Mes, `AAAA-MM`", example = "2026-09") String period,
		@Schema(description = "Altas; `null` si el mes no está generado (sin barra)", example = "3") Integer hires,
		@Schema(description = "Bajas; `null` si el mes no está generado (sin barra)", example = "3") Integer departures) {
}
