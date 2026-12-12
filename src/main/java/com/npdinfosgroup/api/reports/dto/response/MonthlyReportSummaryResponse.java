package com.npdinfosgroup.api.reports.dto.response;

import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Un mes del selector del reporte mensual, con su estado y sus cifras")
public record MonthlyReportSummaryResponse(
		@Schema(description = "Mes, `AAAA-MM`", example = "2026-09") String period,
		@Schema(description = "`GENERATED`, `NOT_GENERATED` (aún no generado) o `FAILED` (falló; se reintenta cada hora)") MonthlyReportState status,
		@Schema(description = "Cuándo se generó; `null` si no está generado") OffsetDateTime generatedAt,
		@Schema(description = "`NOT_GENERATED`: cuándo se generará (el 1 del mes siguiente a las 06:00). `FAILED`: el próximo reintento. `null` si está generado o el reintento está apagado") OffsetDateTime nextAttemptAt,
		@Schema(description = "Primer reporte: no hay uno anterior con el que comparar, así que no tiene altas") boolean firstReport,
		@Schema(description = "Colaboradores con proyecto al cierre del mes; `null` si no está generado", example = "161") Integer total,
		@Schema(description = "Altas: no estaban en el reporte anterior; `null` si no está generado", example = "3") Integer hires,
		@Schema(description = "Bajas: quedaron Sin proyecto en el mes; `null` si no está generado", example = "3") Integer departures) {
}
