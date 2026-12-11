package com.npdinfosgroup.api.history.dto.response;

import java.time.Instant;

public record ProjectExit(long employeeId, Instant occurredAt, String client, String project, String npdLead,
		String terminationReason) {
}
