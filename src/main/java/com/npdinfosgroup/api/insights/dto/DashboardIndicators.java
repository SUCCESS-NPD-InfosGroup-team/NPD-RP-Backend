package com.npdinfosgroup.api.insights.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Las cuatro tarjetas del Tablero")
public record DashboardIndicators(
		@Schema(description = "«Recursos activos»: colaboradores que no están de Baja, con o sin proyecto", example = "161") long activeResources,
		@Schema(description = "«Clientes»: clientes con colaboradores, los mismos del gráfico", example = "17") long clients,
		@Schema(description = "Proyectos activos, con o sin equipo", example = "30") long activeProjects,
		@Schema(description = "Nombres de los clientes internos del gráfico", example = "[\"NPD-ADMINISTRACION\"]") List<String> internalClients,
		@Schema(description = "«Vencen en 30 días»: fines de contrato, de asignación y de probatoria entre hoy y hoy + 30 días", example = "5") long dueIn30Days,
		@Schema(description = "«Rol no especificado»: colaboradores que no están de Baja y no tienen rol en el cliente", example = "46") long withoutClientRole,
		@Schema(description = "Porcentaje de «Rol no especificado» sobre «Recursos activos», redondeado; 0 sin colaboradores", example = "29") int withoutClientRolePercent) {
}
