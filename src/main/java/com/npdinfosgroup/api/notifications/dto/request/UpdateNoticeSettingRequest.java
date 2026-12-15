package com.npdinfosgroup.api.notifications.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record UpdateNoticeSettingRequest(
		@Schema(description = "Días antes de la fecha final de cada aviso, del primero al último: 2 en fin de contrato, 1 en fin de probatoria y 3 en fin de asignación", example = "[30, 15]") List<Integer> sendDays,
		@Schema(description = "Ids de los usuarios excluidos del aviso; reemplaza la lista. Uno nuevo debe estar en `recipients`", example = "[9]") List<Long> excludedUserIds) {
}
