package com.npdinfosgroup.api.planner.dto.request;

public record AssignMembersCommand(long projectId, AssignMembersRequest request, String actor) {
}
