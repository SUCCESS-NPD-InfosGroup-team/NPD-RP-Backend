package com.npdinfosgroup.api.history.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Rol y nivel antes y después, con el cliente y proyecto de ese momento, como texto")
public record RoleChangeDetail(
		@Schema(description = "true = «Rol inicial» al contratar: sin valores anteriores") boolean initial,
		String previousRole, @Schema(example = "QA Funcional") String newRole, Short previousLevel,
		@Schema(example = "3") Short newLevel, @Schema(example = "CAJA DE AHORROS") String client,
		@Schema(example = "Caja de Ahorros") String project) {
}
