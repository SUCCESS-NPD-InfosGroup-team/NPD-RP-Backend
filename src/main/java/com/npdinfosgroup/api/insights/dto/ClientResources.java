package com.npdinfosgroup.api.insights.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Un cliente del gráfico «Recursos por cliente»")
public record ClientResources(
		@Schema(description = "Id del cliente", example = "4") long id,
		@Schema(description = "Nombre completo del cliente", example = "BLADEX") String name,
		@Schema(description = "Si es trabajo interno, como NPD-ADMINISTRACION", example = "false") boolean internal,
		@Schema(description = "Colaboradores con proyecto en este cliente, sin contar Baja", example = "24") long resources) {
}
