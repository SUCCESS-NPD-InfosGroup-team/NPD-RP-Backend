package com.npdinfosgroup.api.planner.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resultado de agregar o mover personas a un proyecto")
public record AssignMembersResponse(IdName project, IdName client,
		@Schema(description = "Personas asignadas", example = "3") int assigned,
		@Schema(description = "Las que estaban «Sin proyecto»", example = "2") int added,
		@Schema(description = "Las que cambiaron de proyecto", example = "1") int moved,
		List<MemberSummary> members) {
}
