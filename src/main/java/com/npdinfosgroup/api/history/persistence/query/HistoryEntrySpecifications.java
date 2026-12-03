package com.npdinfosgroup.api.history.persistence.query;

import java.time.LocalDate;

import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import org.springframework.data.jpa.domain.Specification;

/**
 * Filters of a collaborator's timeline. Each one narrows the entries; the timeline combines them so an
 * entry must match all of them.
 */
public final class HistoryEntrySpecifications {

	private HistoryEntrySpecifications() {
	}

	/**
	 * Entries of one collaborator.
	 *
	 * @param employeeId employee id
	 * @return the filter
	 */
	public static Specification<HistoryEntry> ofEmployee(long employeeId) {
		return (root, query, cb) -> cb.equal(root.get("employeeId"), employeeId);
	}

	/**
	 * Entries of one type.
	 *
	 * @param type type of entry
	 * @return the filter
	 */
	public static Specification<HistoryEntry> ofType(HistoryEntryType type) {
		return (root, query, cb) -> cb.equal(root.get("type"), type);
	}

	/**
	 * Entries whose event happened within a range of days.
	 *
	 * @param from first day included
	 * @param to last day included
	 * @return the filter
	 */
	public static Specification<HistoryEntry> between(LocalDate from, LocalDate to) {
		return (root, query, cb) -> cb.between(root.get("eventDate"), from, to);
	}

}
