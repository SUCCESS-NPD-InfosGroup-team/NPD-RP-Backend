package com.npdinfosgroup.api.planner.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Baja del recurso desde su detalle")
public record TerminateResourceRequest(
		@Schema(description = "`version` del registro que se leyó (GET); si otra persona lo cambió después, responde 409", example = "7") Integer version,
		@Schema(description = "Fecha y motivo de la desvinculación") TerminationRequest termination) {
}
