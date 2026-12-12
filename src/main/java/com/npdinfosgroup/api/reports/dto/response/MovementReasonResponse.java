package com.npdinfosgroup.api.reports.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Motivo del movimiento")
public record MovementReasonResponse(
		@Schema(description = "`NEW_IN_REPORT`, `REMOVED_FROM_PROJECT`, `PROJECT_DEACTIVATED` o `TERMINATED`", example = "REMOVED_FROM_PROJECT") String code,
		@Schema(description = "Texto de la columna «Motivo»", example = "Quitado del proyecto") String label) {
}
