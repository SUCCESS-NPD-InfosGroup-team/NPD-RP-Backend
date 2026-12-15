package com.npdinfosgroup.api.planner.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount;
import com.npdinfosgroup.api.planner.persistence.query.RosterEntrySpecifications;
import com.npdinfosgroup.api.planner.persistence.repository.RosterEntryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The collaborators of each client (SCRUM-256), counted over {@code resource_v}: Baja out, Licencia in,
 * people on an inactive project on its client, people without a project or of an inactive client out.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RosterEntryRepositoryTest {

	private static final String TERMINATED = "BAJA";

	@Autowired
	private RosterEntryRepository roster;

	@Autowired
	private JdbcClient jdbc;

	private long positionId;

	private long acmeId;

	private long betaId;

	private long npdId;

	/**
	 * GT ACME: two active, one on Licencia and one on Baja in an active project, plus one active in an
	 * inactive project. GT BETA and the internal GT NPD: two each. GT VACIO: only one person on Baja.
	 * GT NO ESPECIFICADO, inactive like the imported «No especificado»: one active person. Two people
	 * without a project, one of them an NPD lead.
	 */
	@BeforeEach
	void createRoster() {
		positionId = insert("INSERT INTO job_position (name) VALUES ('GT Analista') RETURNING id");
		acmeId = insert("INSERT INTO client (name) VALUES ('GT ACME') RETURNING id");
		betaId = insert("INSERT INTO client (name) VALUES ('GT BETA') RETURNING id");
		npdId = insert("INSERT INTO client (name, is_internal) VALUES ('GT NPD', true) RETURNING id");
		long emptyId = insert("INSERT INTO client (name) VALUES ('GT VACIO') RETURNING id");
		long alpha = insertProject(acmeId, "GT Alpha");
		long old = insertProject(acmeId, "GT Antiguo");
		jdbc.sql("UPDATE project SET active = false WHERE id = :id").param("id", old).update();
		long beta = insertProject(betaId, "GT Beta");
		long admin = insertProject(npdId, "GT Administracion");
		long empty = insertProject(emptyId, "GT Vacio");
		long unspecifiedId = insert("INSERT INTO client (name, active) VALUES ('GT NO ESPECIFICADO', false) RETURNING id");
		long unspecified = insertProject(unspecifiedId, "GT No especificado");
		jdbc.sql("UPDATE project SET active = false WHERE id = :id").param("id", unspecified).update();
		insertEmployee("GT-1", alpha, "ACTIVO");
		insertEmployee("GT-2", alpha, "ACTIVO");
		insertEmployee("GT-3", alpha, "LICENCIA");
		insertEmployee("GT-4", alpha, TERMINATED);
		insertEmployee("GT-5", old, "ACTIVO");
		insertEmployee("GT-6", beta, "ACTIVO");
		insertEmployee("GT-7", beta, "ACTIVO");
		insertEmployee("GT-8", admin, "ACTIVO");
		insertEmployee("GT-9", admin, "ACTIVO");
		insertEmployee("GT-10", empty, TERMINATED);
		insertEmployee("GT-13", unspecified, "ACTIVO");
		insertEmployee("GT-11", null, "ACTIVO");
		insertEmployee("GT-12", null, "ACTIVO");
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE code = 'GT-12'").update();
	}

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'GT-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'GT %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'GT %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'GT %'").update();
	}

	/**
	 * One row per client with current collaborators, from the largest to the smallest and ties by name;
	 * the client with only people on Baja and the inactive client are absent.
	 */
	@Test
	void countsTheCollaboratorsOfEachClient() {
		assertThat(ofThisTest(roster.countByClient(TERMINATED, null, null, null, false)))
			.extracting(ClientHeadcount::clientId, ClientHeadcount::clientName, ClientHeadcount::internal,
					ClientHeadcount::resources)
			.containsExactly(tuple(acmeId, "GT ACME", false, 4L), tuple(betaId, "GT BETA", false, 2L),
					tuple(npdId, "GT NPD", true, 2L));
	}

	/** SCRUM-262: with a client or a status, only the people that match are counted. */
	@Test
	void countsOnlyThePeopleThatMatchTheFilters() {
		assertThat(ofThisTest(roster.countByClient(TERMINATED, acmeId, null, null, false)))
			.extracting(ClientHeadcount::clientId, ClientHeadcount::resources)
			.containsExactly(tuple(acmeId, 4L));
		assertThat(ofThisTest(roster.countByClient(TERMINATED, null, "LICENCIA", null, false)))
			.extracting(ClientHeadcount::clientId, ClientHeadcount::resources)
			.containsExactly(tuple(acmeId, 1L));
		assertThat(roster.countCurrent(TERMINATED, acmeId, null, null, false)).isEqualTo(4);
	}

	/** CA-03: each count equals the rows Recursos lists when filtered by that client, without Baja. */
	@Test
	void matchesTheRosterFilteredByClient() {
		for (ClientHeadcount row : ofThisTest(roster.countByClient(TERMINATED, null, null, null, false))) {
			long listed = roster.count(RosterEntrySpecifications.equalTo("clientId", row.clientId())
				.and(RosterEntrySpecifications.in("statusCode", List.of("ACTIVO", "LICENCIA"))));
			assertThat(row.resources()).as(row.clientName()).isEqualTo(listed);
		}
	}

	/** Only the clients of this test, whatever other data the database has. */
	private static List<ClientHeadcount> ofThisTest(List<ClientHeadcount> rows) {
		return rows.stream().filter(row -> row.clientName().startsWith("GT ")).toList();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertProject(long clientId, String name) {
		return jdbc.sql("INSERT INTO project (client_id, name) VALUES (:client, :name) RETURNING id")
			.param("client", clientId)
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private void insertEmployee(String code, Long project, String status) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status), :project)""")
			.param("code", code)
			.param("position", positionId)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.update();
	}

}
