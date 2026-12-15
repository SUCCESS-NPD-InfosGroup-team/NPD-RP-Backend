package com.npdinfosgroup.api.insights.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una barra de los gráficos «Recursos por estado», «Recursos por situación» y «Distribución por género»")
public record CategoryResources(
		@Schema(description = "Código del estado, de la situación o del género", example = "ACTIVO") String code,
		@Schema(description = "Nombre para mostrar", example = "Activo") String label,
		@Schema(description = "Personas en esta categoría", example = "160") long resources) {
}
