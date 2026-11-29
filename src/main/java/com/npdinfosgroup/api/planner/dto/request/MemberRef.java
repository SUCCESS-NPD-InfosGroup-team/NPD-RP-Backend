package com.npdinfosgroup.api.planner.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una persona a quitar del proyecto")
public record MemberRef(
		@Schema(description = "Id del recurso", example = "1003") Long employeeId,
		@Schema(description = "`version` que mostró la pantalla", example = "4") Integer version) {
}
