package com.npdinfosgroup.api.insights.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resumen del Tablero: las tarjetas y el gráfico «Recursos por cliente»")
public record DashboardSummaryResponse(DashboardIndicators indicators,
		@Schema(description = "Clientes con colaboradores, de mayor a menor y, si empatan, por nombre; vacío sin colaboradores") List<ClientResources> clients) {
}
