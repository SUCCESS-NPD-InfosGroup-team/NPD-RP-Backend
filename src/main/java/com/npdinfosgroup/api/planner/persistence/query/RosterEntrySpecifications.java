package com.npdinfosgroup.api.planner.persistence.query;

import java.time.LocalDate;
import java.util.Collection;

import com.npdinfosgroup.api.planner.persistence.entity.RosterEntry;
import org.springframework.data.jpa.domain.Specification;

/**
 * Filters of the roster search. Each one narrows the rows; the search combines them so a row must match
 * all of them.
 */
public final class RosterEntrySpecifications {

	private static final char LIKE_ESCAPE = '\\';

	private static final String PROJECT_ID = "projectId";

	private static final String NPD_LEAD = "npdLead";

	private RosterEntrySpecifications() {
	}

	/**
	 * Rows whose name, employee number, project or client contain a text.
	 *
	 * @param normalizedText text in lower case and without accents, like the {@code search_text} column
	 * @return the filter
	 */
	public static Specification<RosterEntry> containing(String normalizedText) {
		String pattern = "%" + normalizedText.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return (root, query, cb) -> cb.like(root.get("searchText"), pattern, LIKE_ESCAPE);
	}

	/**
	 * Rows with a value in a column.
	 *
	 * @param attribute attribute of {@link RosterEntry}, for example {@code clientId}
	 * @param value the value
	 * @return the filter
	 */
	public static Specification<RosterEntry> equalTo(String attribute, Object value) {
		return (root, query, cb) -> cb.equal(root.get(attribute), value);
	}

	/**
	 * Rows whose column holds one of some values.
	 *
	 * @param attribute attribute of {@link RosterEntry}, for example {@code statusCode}
	 * @param values the accepted values
	 * @return the filter
	 */
	public static Specification<RosterEntry> in(String attribute, Collection<?> values) {
		return (root, query, cb) -> root.get(attribute).in(values);
	}

	/**
	 * Rows without a value in a column, for example people without a role in the client.
	 *
	 * @param attribute attribute of {@link RosterEntry}, for example {@code clientRoleId}
	 * @return the filter
	 */
	public static Specification<RosterEntry> isNull(String attribute) {
		return (root, query, cb) -> cb.isNull(root.get(attribute));
	}

	/**
	 * People who can be added to a project: everyone not on Baja and not already in it, with or without
	 * another project.
	 *
	 * @param projectId the project
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @return the filter
	 */
	public static Specification<RosterEntry> candidatesFor(long projectId, String terminatedStatus) {
		return (root, query, cb) -> cb.and(cb.notEqual(root.get("statusCode"), terminatedStatus),
				cb.or(cb.isNull(root.get(PROJECT_ID)), cb.notEqual(root.get(PROJECT_ID), projectId)));
	}

	/**
	 * People with «En periodo de prueba» checked, not on Baja, whose day 90 is between two days, both
	 * included (SCRUM-243).
	 *
	 * @param from first day
	 * @param to last day
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @return the filter
	 */
	public static Specification<RosterEntry> probationEndingBetween(LocalDate from, LocalDate to,
			String terminatedStatus) {
		return (root, query, cb) -> cb.and(cb.isTrue(root.get("onProbation")),
				cb.notEqual(root.get("statusCode"), terminatedStatus),
				cb.between(root.get("probationEndDate"), from, to));
	}

	/**
	 * Assignments in an active project, of people not on Baja, whose end date in the project is between
	 * two days, both included (SCRUM-244). Indefinite assignments (no end date) never match.
	 *
	 * @param from first day
	 * @param to last day
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @return the filter
	 */
	public static Specification<RosterEntry> assignmentsEndingBetween(LocalDate from, LocalDate to,
			String terminatedStatus) {
		return (root, query, cb) -> cb.and(cb.isNotNull(root.get(PROJECT_ID)), cb.isTrue(root.get("projectActive")),
				cb.notEqual(root.get("statusCode"), terminatedStatus),
				cb.between(root.get("projectEndDate"), from, to));
	}

	/**
	 * Collaborators «Sin proyecto»: people without a project who are not NPD leads (SCRUM-242).
	 *
	 * @return the filter
	 */
	public static Specification<RosterEntry> withoutProject() {
		return (root, query, cb) -> cb.and(cb.isNull(root.get(PROJECT_ID)), cb.isFalse(root.get(NPD_LEAD)));
	}

	/**
	 * Orders the rows: collaborators «Sin proyecto» first, then by name; NPD leads without a project go
	 * with the rest. It does not filter, nor order a count.
	 *
	 * @return the ordering, as a filter that matches every row
	 */
	public static Specification<RosterEntry> withoutProjectFirst() {
		return (root, query, cb) -> {
			if (query != null && !Long.class.equals(query.getResultType())) {
				query.orderBy(cb.asc(cb.selectCase()
					.when(cb.and(cb.isNull(root.get(PROJECT_ID)), cb.isFalse(root.get(NPD_LEAD))), 0)
					.otherwise(1)),
						cb.asc(root.get("fullName")), cb.asc(root.get("id")));
			}
			return cb.conjunction();
		};
	}

}
