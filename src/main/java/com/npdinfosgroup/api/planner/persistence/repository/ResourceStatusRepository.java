package com.npdinfosgroup.api.planner.persistence.repository;

import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.ResourceStatus;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Employment statuses (Activo, Licencia, Baja). Not one of the {@link Catalog}s: the API reads and
 * writes them by code, not by id.
 */
public interface ResourceStatusRepository extends JpaRepository<ResourceStatus, Short> {

	/**
	 * Active statuses in their usual order (Activo, Licencia, Baja).
	 *
	 * @return the statuses
	 */
	List<ResourceStatus> findByActiveTrueOrderByIdAsc();

	/**
	 * An active status by its code.
	 *
	 * @param code status code (ACTIVO, LICENCIA, BAJA)
	 * @return the status, or empty if there is no active status with that code
	 */
	Optional<ResourceStatus> findByCodeAndActiveTrue(String code);

	/**
	 * How many records each status has, Baja included, for the «Recursos por estado» chart of the Tablero
	 * (SCRUM-258). It starts from the catalog, so a status with nobody is a 0 and not a missing row, and
	 * it keeps the inactive statuses, so the counts add up to every record. The filters of the Tablero
	 * (SCRUM-262) go in the join, so a status nobody matches is still a 0.
	 *
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return one row per status of the catalog, in its usual order (Activo, Licencia, Baja)
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(s.code, s.name, count(r))
			FROM ResourceStatus s LEFT JOIN RosterEntry r ON r.statusCode = s.code""" + RosterEntryRepository.FILTERS + """
			GROUP BY s.id, s.code, s.name
			ORDER BY s.id""")
	List<CodeHeadcount> headcounts(@Param("clientId") Long clientId, @Param("status") String status,
			@Param("clientRoleId") Long clientRoleId, @Param("withoutClientRole") boolean withoutClientRole);

}
