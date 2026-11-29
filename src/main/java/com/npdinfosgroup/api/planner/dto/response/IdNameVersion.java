package com.npdinfosgroup.api.planner.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record IdNameVersion(long id, String name,
		@Schema(description = "Nueva `version` del registro", example = "5") int version) {
}
