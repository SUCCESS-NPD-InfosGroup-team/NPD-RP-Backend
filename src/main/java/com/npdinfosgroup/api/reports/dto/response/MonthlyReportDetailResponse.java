package com.npdinfosgroup.api.reports.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "El reporte de un mes: estado, cifras y el gráfico de los últimos 12 meses")
public record MonthlyReportDetailResponse(
		@Schema(description = "Mes, `AAAA-MM`", example = "2026-09") String period,
		@Schema(description = "`GENERATED`, `NOT_GENERATED` o `FAILED`") MonthlyReportState status,
		@Schema(description = "Cuándo se generó; `null` si no está generado") OffsetDateTime generatedAt,
		@Schema(description = "Cuándo se generará o se reintentará; `null` si está generado") OffsetDateTime nextAttemptAt,
		@Schema(description = "Primer reporte, sin altas") boolean firstReport,
		@Schema(description = "Total de colaboradores al cierre del mes", example = "161") Integer total,
		@Schema(description = "Altas", example = "3") Integer hires,
		@Schema(description = "Bajas", example = "3") Integer departures,
		@Schema(description = "Variación neta: altas − bajas", example = "0") Integer netChange,
		@Schema(description = "Los 12 meses que terminan en el mes actual (o en `period`, si es más antiguo), del más antiguo al más reciente") List<MonthlySeriesPoint> series) {
}
