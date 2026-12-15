package com.npdinfosgroup.api.notifications.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeLastChangeResponse(
		@Schema(description = "Quién guardó el cambio", example = "María Pérez") String by,
		@Schema(description = "Cuándo") Instant at) {
}
