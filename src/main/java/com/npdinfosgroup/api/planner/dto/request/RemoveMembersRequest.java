package com.npdinfosgroup.api.planner.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Quitar varias personas de un proyecto")
public record RemoveMembersRequest(@Schema(description = "De 1 a 100 personas del proyecto, sin repetir") List<MemberRef> members) {
}
