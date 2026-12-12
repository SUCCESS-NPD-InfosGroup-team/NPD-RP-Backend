package com.npdinfosgroup.api.history.persistence.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.query.TypeCount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Entries of the collaborators' history (HU-05).
 */
public interface HistoryEntryRepository
		extends JpaRepository<HistoryEntry, Long>, JpaSpecificationExecutor<HistoryEntry> {

	/**
	 * How many entries of each type a collaborator has within a range of days, for the counts of the
	 * timeline filters.
	 *
	 * @param employeeId employee id
	 * @param from first day included
	 * @param to last day included
	 * @return one count per type with entries; a type without entries is absent
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.history.persistence.query.TypeCount(e.type, count(e))
			FROM HistoryEntry e
			WHERE e.employeeId = :employeeId AND e.eventDate BETWEEN :from AND :to
			GROUP BY e.type""")
	List<TypeCount> countByType(@Param("employeeId") long employeeId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);

	/**
	 * Every entry of a collaborator in timeline order, for the summary panel.
	 *
	 * @param employeeId employee id
	 * @return the entries, newest event first and, for the same day, last logged first
	 */
	List<HistoryEntry> findByEmployeeIdOrderByEventDateDescIdDesc(long employeeId);

	/**
	 * The latest entry of a type, the last one logged: for role changes, the role and level a person holds.
	 *
	 * @param employeeId employee id
	 * @param type entry type
	 * @return the entry, or empty if the person has none of that type
	 */
	Optional<HistoryEntry> findFirstByEmployeeIdAndTypeOrderByIdDesc(long employeeId, HistoryEntryType type);

	/**
	 * The "Rol inicial" of a collaborator, the role at hire.
	 *
	 * @param employeeId employee id
	 * @return the entry, or empty if the person has none
	 */
	Optional<HistoryEntry> findFirstByEmployeeIdAndInitialRoleTrue(long employeeId);

	/**
	 * Whether a collaborator has an evaluation of a kind, to decide the kind of a new one (SCRUM-249).
	 *
	 * @param employeeId employee id
	 * @param type {@link HistoryEntryType#EVALUATION}
	 * @param kind kind of evaluation, e.g. {@link EvaluationKind#PROBATION}
	 * @return {@code true} if there is at least one
	 */
	boolean existsByEmployeeIdAndTypeAndEvaluationKind(long employeeId, HistoryEntryType type, EvaluationKind kind);

	/**
	 * Of some collaborators, the ones with at least one evaluation of a kind, in one query for the
	 * probation end notice (SCRUM-243).
	 *
	 * @param ids employee ids, not empty
	 * @param type {@link HistoryEntryType#EVALUATION}
	 * @param kind kind of evaluation, e.g. {@link EvaluationKind#PROBATION}
	 * @return the ids that have one, each once
	 */
	@Query("""
			SELECT DISTINCT e.employeeId FROM HistoryEntry e
			WHERE e.employeeId IN :ids AND e.type = :type AND e.evaluationKind = :kind""")
	List<Long> findEmployeesWithEvaluation(@Param("ids") Collection<Long> ids, @Param("type") HistoryEntryType type,
			@Param("kind") EvaluationKind kind);

}
