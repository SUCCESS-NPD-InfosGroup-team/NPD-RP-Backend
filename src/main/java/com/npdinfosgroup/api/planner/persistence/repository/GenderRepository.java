package com.npdinfosgroup.api.planner.persistence.repository;

import java.util.List;

import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.Gender;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Genders of the employees.
 */
public interface GenderRepository extends CatalogEntityRepository<Gender, Short> {

	@Override
	default Catalog catalog() {
		return Catalog.GENDERS;
	}

	/**
	 * How many employees each active gender has, except those with a status, for the «Distribución por
	 * género» chart of the Tablero (SCRUM-110). It starts from the catalog, so a gender with nobody is a 0
	 * and not a missing row. Only the people of {@code resource_v} that match the filters of the Tablero
	 * (SCRUM-262) count, since {@code Employee} has no client.
	 *
	 * @param excludedStatus status code of the employees left out (Baja)
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return one row per active gender, in the order they were seeded (F, M)
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(g.code, g.name,
			       (SELECT count(e) FROM Employee e
			        WHERE e.genderId = g.id AND e.id IN (SELECT r.id FROM RosterEntry r
			              WHERE r.statusCode <> :excludedStatus""" + RosterEntryRepository.FILTERS + """
			        )))
			FROM Gender g
			WHERE g.active = true
			ORDER BY g.id""")
	List<CodeHeadcount> activeHeadcounts(@Param("excludedStatus") String excludedStatus,
			@Param("clientId") Long clientId, @Param("status") String status,
			@Param("clientRoleId") Long clientRoleId, @Param("withoutClientRole") boolean withoutClientRole);

}
