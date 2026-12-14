package com.npdinfosgroup.api.planner.persistence.repository;

import java.util.Collection;
import java.util.List;

import com.npdinfosgroup.api.planner.persistence.entity.RosterEntry;
import com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import com.npdinfosgroup.api.planner.persistence.query.RoleHeadcount;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Rows of the roster, from the {@code resource_v} view (read only), filtered with
 * {@link com.npdinfosgroup.api.planner.persistence.query.RosterEntrySpecifications}, with the totals of
 * its groups from {@link RosterGroupTotals}.
 */
public interface RosterEntryRepository
		extends Repository<RosterEntry, Long>, JpaSpecificationExecutor<RosterEntry>, RosterGroupTotals {

	/**
	 * The optional filters of the Tablero (SCRUM-262) on the people {@code r} of a count: each one is left
	 * out when its parameter is {@code null}, or {@code false} for {@code withoutClientRole}.
	 */
	String FILTERS = """
			 AND (:clientId IS NULL OR r.clientId = :clientId)
			 AND (:status IS NULL OR r.statusCode = :status)
			 AND (:clientRoleId IS NULL OR r.clientRoleId = :clientRoleId)
			 AND (:withoutClientRole = false OR r.clientRoleId IS NULL)
			""";

	/**
	 * How many collaborators there are, Baja left out, with or without a project or a role.
	 *
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return the number of collaborators
	 */
	@Query("SELECT count(r) FROM RosterEntry r WHERE r.statusCode <> :terminatedStatus" + FILTERS)
	long countCurrent(@Param("terminatedStatus") String terminatedStatus, @Param("clientId") Long clientId,
			@Param("status") String status, @Param("clientRoleId") Long clientRoleId,
			@Param("withoutClientRole") boolean withoutClientRole);

	/**
	 * How many collaborators each client has, from the same rows Recursos lists: each person counts once,
	 * on the client of their project, even when the project is inactive. People without a project have
	 * no client and are left out, and so are the people of an inactive client: the imported «No
	 * especificado» one, which is not a real client. {@code resource_v} has no internal flag, so the client
	 * is joined by id.
	 *
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return one row per client with collaborators, from the largest to the smallest, ties by name
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount(
			       r.clientId, r.clientName, c.internal, count(r))
			FROM RosterEntry r JOIN Client c ON c.id = r.clientId
			WHERE r.clientId IS NOT NULL AND r.statusCode <> :terminatedStatus AND c.active = true""" + FILTERS + """
			GROUP BY r.clientId, r.clientName, c.internal
			ORDER BY count(r) DESC, r.clientName ASC""")
	List<ClientHeadcount> countByClient(@Param("terminatedStatus") String terminatedStatus,
			@Param("clientId") Long clientId, @Param("status") String status,
			@Param("clientRoleId") Long clientRoleId, @Param("withoutClientRole") boolean withoutClientRole);

	/**
	 * How many collaborators each situation has, from the same column Recursos shows and filters by. The
	 * view gives each person one situation: an NPD lead without a project is {@code LIDER_NPD}, never
	 * {@code SIN_PROYECTO}. Situations have no table, so the code is also the name.
	 *
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return one row per situation with collaborators, in no given order
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(
			       r.situation, r.situation, count(r))
			FROM RosterEntry r
			WHERE r.statusCode <> :terminatedStatus""" + FILTERS + """
			GROUP BY r.situation""")
	List<CodeHeadcount> countBySituation(@Param("terminatedStatus") String terminatedStatus,
			@Param("clientId") Long clientId, @Param("status") String status,
			@Param("clientRoleId") Long clientRoleId, @Param("withoutClientRole") boolean withoutClientRole);

	/**
	 * How many collaborators each role in the client has, with or without a project. People without a role
	 * are left out: they are the «Rol no especificado» count.
	 *
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @param clientId only the people of this client, or {@code null} for every client
	 * @param status only the people with this status code, or {@code null} for every status
	 * @param clientRoleId only the people with this role in the client, or {@code null} for every role
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return one row per role with collaborators, from the largest to the smallest, ties by name
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.RoleHeadcount(
			       r.clientRoleId, r.clientRole, count(r))
			FROM RosterEntry r
			WHERE r.clientRoleId IS NOT NULL AND r.statusCode <> :terminatedStatus""" + FILTERS + """
			GROUP BY r.clientRoleId, r.clientRole
			ORDER BY count(r) DESC, r.clientRole ASC""")
	List<RoleHeadcount> countByClientRole(@Param("terminatedStatus") String terminatedStatus,
			@Param("clientId") Long clientId, @Param("status") String status,
			@Param("clientRoleId") Long clientRoleId, @Param("withoutClientRole") boolean withoutClientRole);

	/**
	 * The collaborators a monthly report counts (SCRUM-265 design, Decision 2): everyone not on Baja,
	 * Licencia included, who is an NPD lead (never Sin proyecto) or whose project belongs to an active client.
	 * People of an inactive client, the imported «No especificado», are Sin proyecto.
	 *
	 * @param terminatedStatus status code of the people left out (Baja)
	 * @return the rows, by name
	 */
	@Query("""
			SELECT r FROM RosterEntry r LEFT JOIN Client c ON c.id = r.clientId
			WHERE r.statusCode <> :terminatedStatus AND (r.npdLead = true OR c.active = true)
			ORDER BY r.fullName ASC, r.id ASC""")
	List<RosterEntry> findMonthlyRoster(@Param("terminatedStatus") String terminatedStatus);

	/**
	 * Some rows of the roster, whatever their status.
	 *
	 * @param ids employee ids
	 * @return the rows that exist, in no given order
	 */
	List<RosterEntry> findByIdIn(Collection<Long> ids);

}
