package com.npdinfosgroup.api.notifications.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeRoleResponse(
		@Schema(description = "Código del rol", example = "customer-success") String role,
		@Schema(description = "Usuarios ACTIVE con el rol, antes de la lista de exclusión", example = "3") int count) {
}
