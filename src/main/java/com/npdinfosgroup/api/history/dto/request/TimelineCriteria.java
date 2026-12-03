package com.npdinfosgroup.api.history.dto.request;

import java.time.LocalDate;

import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;

public record TimelineCriteria(HistoryEntryType type, LocalDate from, LocalDate to) {
}
