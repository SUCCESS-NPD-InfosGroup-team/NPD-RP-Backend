package com.npdinfosgroup.api.planner.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resultado de quitar personas de un proyecto: quedan «Sin proyecto»")
public record RemoveMembersResponse(IdName project,
		@Schema(description = "Personas quitadas", example = "2") int removed,
		@Schema(description = "Cada persona con su nueva `version`") List<IdNameVersion> members) {
}
