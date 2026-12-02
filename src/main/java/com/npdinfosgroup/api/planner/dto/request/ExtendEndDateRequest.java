package com.npdinfosgroup.api.planner.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Nueva fecha final de un recurso pendiente de confirmación")
public record ExtendEndDateRequest(
		@Schema(description = "`version` del registro que se leyó (GET); si otra persona lo cambió después, responde 409", example = "7") Integer version,
		@Schema(description = "Nueva fecha final; no antes de hoy. Va esta fecha o indefinite = true", example = "2027-03-31") LocalDate endDate,
		@Schema(description = "Sin fecha final (indefinido); null = false") Boolean indefinite) {
}
