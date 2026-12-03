package com.npdinfosgroup.api.history.persistence.repository;

import java.util.List;

import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Entries of the collaborators' history (HU-05).
 */
public interface HistoryEntryRepository
		extends JpaRepository<HistoryEntry, Long>, JpaSpecificationExecutor<HistoryEntry> {

	/**
	 * Every entry of a collaborator in timeline order, for the summary panel.
	 *
	 * @param employeeId employee id
	 * @return the entries, newest event first and, for the same day, last logged first
	 */
	List<HistoryEntry> findByEmployeeIdOrderByEventDateDescIdDesc(long employeeId);

}
