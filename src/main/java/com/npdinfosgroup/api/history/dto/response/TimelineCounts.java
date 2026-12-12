package com.npdinfosgroup.api.history.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Número de cada filtro del historial")
public record TimelineCounts(@Schema(description = "«Todos»", example = "8") long all,
		@Schema(example = "3") long evaluation, @Schema(example = "2") long recognition,
		@Schema(example = "1") long incident, @Schema(example = "2") long roleChange) {
}
