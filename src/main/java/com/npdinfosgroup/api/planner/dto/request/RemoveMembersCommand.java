package com.npdinfosgroup.api.planner.dto.request;

public record RemoveMembersCommand(long projectId, RemoveMembersRequest request, String actor) {
}
