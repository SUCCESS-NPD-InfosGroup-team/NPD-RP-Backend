package com.npdinfosgroup.api.notifications.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticePreviewRecipientResponse(
		@Schema(description = "Nombre completo", example = "Natalia Rivera") String fullName,
		@Schema(description = "Correo", example = "natalia.rivera@infosgroup.com") String email,
		@Schema(description = "Está en la lista de exclusión: se muestra tachado y no recibe el aviso", example = "true") boolean excluded) {
}
