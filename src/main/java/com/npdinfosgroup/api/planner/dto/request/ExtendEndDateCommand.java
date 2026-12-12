package com.npdinfosgroup.api.planner.dto.request;

import java.time.LocalDate;

public record ExtendEndDateCommand(long id, Integer version, LocalDate endDate, boolean indefinite, String actor) {
}
