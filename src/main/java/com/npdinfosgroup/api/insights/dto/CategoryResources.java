package com.npdinfosgroup.api.insights.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una barra de los gráficos «Recursos por estado» y «Recursos por situación»")
public record CategoryResources(
		@Schema(description = "Código del estado o de la situación", example = "ACTIVO") String code,
		@Schema(description = "Nombre para mostrar", example = "Activo") String label,
		@Schema(description = "Personas en esta categoría", example = "160") long resources) {
}
