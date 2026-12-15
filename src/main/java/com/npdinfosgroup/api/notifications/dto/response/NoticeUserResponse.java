package com.npdinfosgroup.api.notifications.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeUserResponse(
		@Schema(description = "Id del usuario", example = "7") long userId,
		@Schema(description = "Nombre completo", example = "Kathya Solís") String fullName,
		@Schema(description = "Correo", example = "kathya.solis@infosgroup.com") String email,
		@Schema(description = "Código del rol", example = "customer-success") String role) {
}
