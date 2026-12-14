package com.npdinfosgroup.api.notifications.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeExclusionResponse(
		@Schema(description = "Id del usuario excluido", example = "9") long userId,
		@Schema(description = "Nombre completo", example = "Natalia Rivera") String fullName,
		@Schema(description = "Correo", example = "natalia.rivera@infosgroup.com") String email,
		@Schema(description = "Código del rol actual", example = "customer-success") String role,
		@Schema(description = "Quién la excluyó", example = "María Pérez") String excludedBy,
		@Schema(description = "Cuándo") Instant excludedAt) {
}
