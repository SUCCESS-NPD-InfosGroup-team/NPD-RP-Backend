package com.npdinfosgroup.api.notifications.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticePreviewResponse(
		@Schema(description = "false si nada de este aviso termina en el próximo año: no hay vista previa", example = "true") boolean available,
		@Schema(description = "Asunto del correo", example = "Fin de contrato próximo: BANESCO · Portal (30 días)") String subject,
		@Schema(description = "Usuarios ACTIVE del rol del «Para», con los excluidos marcados") List<NoticePreviewRecipientResponse> to,
		@Schema(description = "Usuarios ACTIVE del rol de la copia, con los excluidos marcados; vacío si no lleva copia") List<NoticePreviewRecipientResponse> cc,
		@Schema(description = "El correo en HTML, tal como se envía") String html) {
}
