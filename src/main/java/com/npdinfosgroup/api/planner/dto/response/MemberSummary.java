package com.npdinfosgroup.api.planner.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una persona asignada")
public record MemberSummary(long id, String name,
		@Schema(description = "Proyecto del que salió; null = estaba «Sin proyecto»") IdName previousProject,
		@Schema(description = "Fecha final en el proyecto; null con indefinido") LocalDate endDate, boolean indefinite,
		@Schema(description = "Nueva `version` del registro", example = "3") int version) {
}
