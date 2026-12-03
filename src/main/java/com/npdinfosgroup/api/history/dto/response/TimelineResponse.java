package com.npdinfosgroup.api.history.dto.response;

import java.util.List;

import com.npdinfosgroup.api.shared.dto.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Historial de un colaborador: una página de entradas, el rango aplicado y los conteos por tipo")
public record TimelineResponse(
		@Schema(description = "Entradas de la página, la fecha más reciente primero") List<TimelineEntryResponse> items,
		PageInfo page,
		@Schema(description = "Rango aplicado, para «Desde» y «Hasta»") DateRange range,
		@Schema(description = "Entradas de cada tipo en el rango, sin aplicar el filtro de tipo") TimelineCounts counts) {
}
