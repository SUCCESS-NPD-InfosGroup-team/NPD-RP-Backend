package com.npdinfosgroup.api.planner.dto.request;

import java.time.LocalDate;

public record TerminateResourceCommand(long id, Integer version, LocalDate terminationDate, Short reasonId,
		String actor) {
}
