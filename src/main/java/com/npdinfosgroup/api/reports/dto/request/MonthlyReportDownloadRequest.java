package com.npdinfosgroup.api.reports.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Descarga de un reporte mensual, para la auditoría")
public record MonthlyReportDownloadRequest(
		@Schema(description = "Formato del archivo descargado", allowableValues = { "XLSX", "PDF" },
				example = "XLSX") String format) {
}
