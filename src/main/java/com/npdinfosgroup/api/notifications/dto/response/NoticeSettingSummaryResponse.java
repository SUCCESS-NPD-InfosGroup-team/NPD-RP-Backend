package com.npdinfosgroup.api.notifications.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeSettingSummaryResponse(
		@Schema(description = "Aviso", example = "client-contract-end") String type,
		@Schema(description = "Días antes de la fecha final de cada aviso, del primero al último", example = "[30, 15]") List<Integer> sendDays,
		@Schema(description = "Personas en la lista de exclusión", example = "1") int excludedCount) {
}
