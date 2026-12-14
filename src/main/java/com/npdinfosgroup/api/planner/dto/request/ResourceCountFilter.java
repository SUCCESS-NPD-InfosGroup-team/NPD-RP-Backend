package com.npdinfosgroup.api.planner.dto.request;

public record ResourceCountFilter(Long clientId, String status, Long clientRoleId, boolean withoutClientRole) {

	public static final ResourceCountFilter NONE = new ResourceCountFilter(null, null, null, false);

}
