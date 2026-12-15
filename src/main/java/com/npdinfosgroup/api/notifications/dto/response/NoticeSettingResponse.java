package com.npdinfosgroup.api.notifications.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeSettingResponse(
		@Schema(description = "Aviso", example = "client-contract-end") String type,
		@Schema(description = "Días antes de la fecha final de cada aviso, del primero al último", example = "[30, 15]") List<Integer> sendDays,
		@Schema(description = "Fin de probatoria: cada cuántos días se reenvía mientras no haya evaluación; null en los otros avisos", example = "7") Integer resendEveryDays,
		@Schema(description = "Remitente, fijo", example = "noreply@npdinfos.com") String from,
		@Schema(description = "Rol del «Para» y cuántos usuarios ACTIVE tiene") NoticeRoleResponse to,
		@Schema(description = "Rol de la copia; null si el aviso no lleva copia") NoticeRoleResponse cc,
		@Schema(description = "Usuarios ACTIVE de los roles del aviso: entre ellos se busca a quién excluir") List<NoticeUserResponse> recipients,
		@Schema(description = "Lista de exclusión, de la más antigua a la más reciente") List<NoticeExclusionResponse> exclusions,
		@Schema(description = "Último cambio guardado; null si nunca se cambió") NoticeLastChangeResponse lastChange) {
}
