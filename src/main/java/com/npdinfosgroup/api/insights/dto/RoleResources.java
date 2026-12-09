package com.npdinfosgroup.api.insights.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Un rol del gráfico «Recursos por rol»")
public record RoleResources(
		@Schema(description = "Id del rol en el cliente", example = "3") long id,
		@Schema(description = "Nombre completo del rol", example = "QA Funcional") String name,
		@Schema(description = "Colaboradores con este rol, sin contar Baja", example = "72") long resources) {
}
