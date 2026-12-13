package com.npdinfosgroup.api.insights.dto;

import java.util.List;

import com.npdinfosgroup.api.planner.dto.response.UpcomingEventResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resumen del Tablero: las tarjetas, los gráficos por cliente, estado, situación, rol y género, y los vencimientos próximos")
public record DashboardSummaryResponse(DashboardIndicators indicators,
		@Schema(description = "Clientes con colaboradores, de mayor a menor y, si empatan, por nombre; vacío sin colaboradores") List<ClientResources> clients,
		@Schema(description = "Todos los estados del catálogo en su orden (Activo, Licencia, Baja), con 0 si no hay nadie; cuenta todos los registros, Baja incluida") List<CategoryResources> statuses,
		@Schema(description = "Las cuatro situaciones en orden (Asignado, Pendiente de confirmación, Sin proyecto, Líder NPD), con 0 si no hay nadie; sin contar Baja") List<CategoryResources> situations,
		@Schema(description = "Roles en el cliente con colaboradores, de mayor a menor y, si empatan, por nombre; sin contar Baja. Los que no tienen rol son `indicators.withoutClientRole`") List<RoleResources> roles,
		@Schema(description = "«Distribución por género»: los géneros activos del catálogo en su orden (Femenino, Masculino), con 0 si no hay nadie, y al final «No especificado» (`NO_ESPECIFICADO`, también con 0) para quien no tiene género o tiene uno inactivo; sin contar Baja, suman `indicators.activeResources`. Solo totales: no hay lista de personas por género") List<CategoryResources> genders,
		@Schema(description = "«Vencimientos próximos»: fines de contrato, de asignación y de probatoria entre hoy y hoy + 30 días, por fecha; la misma fila que «Arribos próximos». Su tamaño es `indicators.dueIn30Days`") List<UpcomingEventResponse> upcomingEnds) {
}
