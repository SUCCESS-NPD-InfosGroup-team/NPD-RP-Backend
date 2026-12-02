package com.npdinfosgroup.api.planner.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.sql.Types;
import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * "Registrar baja" from the resource detail (HU-09) through the API: the record it leaves, the errors,
 * the stale version, the resource already on Baja and security.
 * <p>
 * Lidia leads Ana, who is Activo on Core QA with a role, end date, client contact and laptop, and Ana
 * leads Beto. The requests commit, so each test cleans up.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class ResourceTerminationControllerTest {

	private static final String TERMINATION = "/api/v1/planner/resources/{id}/termination";

	private static final String ADMIN = "operations-administrator";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	private long lidia;

	private long ana;

	private long beto;

	private long resignation;

	/** The project and the people of the class comment. */
	@BeforeEach
	void createPeople() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('TR Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('TR BANCO') RETURNING id");
		long coreId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'TR Core QA') RETURNING id");
		jdbc.sql("INSERT INTO client_role (name) VALUES ('TR QA')").update();
		lidia = insertEmployee("1", "Lidia Lead", positionId, null);
		ana = insertEmployee("2", "Ana Abrego", positionId, coreId);
		beto = insertEmployee("3", "Beto Batista", positionId, null);
		jdbc.sql("UPDATE employee SET leader_id = :ana WHERE id = :beto").param("ana", ana).param("beto", beto).update();
		jdbc.sql("""
				UPDATE employee SET leader_id = :lead, project_end_date = DATE '2027-06-30', client_contact_email = 'jefe@banco.com',
				       client_role_id = (SELECT id FROM client_role WHERE name = 'TR QA'),
				       equipment_provider_id = (SELECT id FROM equipment_provider WHERE code = 'INFOS')
				WHERE id = :ana""")
			.param("lead", lidia)
			.param("ana", ana)
			.update();
		resignation = insert("SELECT id FROM termination_reason WHERE code = 'RENUNCIA_VOLUNTARIA'");
	}

	/** Leaves the database as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'TR%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'TR%'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'TR %'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'TR %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'TR %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'TR %'").update();
	}

	/**
	 * Ana goes on Baja with her termination and leaves the project with its data; the change is
	 * audited and Beto keeps her as his lead.
	 */
	@Test
	void putsTheResourceOnBaja() {
		post(ADMIN, ana, body(0, "\"2026-11-28\"", resignation)).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.status.code").isEqualTo("BAJA")
			.jsonPath("$.termination.date").isEqualTo("2026-11-28")
			.jsonPath("$.termination.reason.name").isEqualTo("Renuncia voluntaria")
			.jsonPath("$.assignment").doesNotExist()
			.jsonPath("$.version").isEqualTo(1)
			.jsonPath("$.updatedBy").isEqualTo(TestSecurityConfiguration.usernameOf(ADMIN));

		assertThat(jdbc.sql("""
				SELECT count(*) FROM employee WHERE id = :id AND project_id IS NULL AND leader_id IS NULL
				  AND client_role_id IS NULL AND project_end_date IS NULL AND client_contact_email IS NULL
				  AND equipment_provider_id IS NULL""")
			.param("id", ana)
			.query(Long.class)
			.single()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT field FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", ana)
			.query(String.class)
			.list()).contains("status", "termination.date", "termination.reason", "assignment.project");
		assertThat(jdbc.sql("SELECT leader_id FROM employee WHERE id = :beto").param("beto", beto)
			.query(Long.class)
			.single()).isEqualTo(ana);
	}

	/** Missing data and a date before the hire date come together, and nothing changes. */
	@Test
	void reportsEveryInvalidField() {
		post(ADMIN, ana, "{}").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[*].field").isEqualTo(List.of("termination.date", "termination.reasonId", "version"))
			.jsonPath("$.errors[*].code").isEqualTo(List.of("REQUIRED", "REQUIRED", "REQUIRED"));
		post(ADMIN, ana, body(0, "\"2024-12-31\"", resignation)).expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].field").isEqualTo("termination.date")
			.jsonPath("$.errors[0].code").isEqualTo("DATE_BEFORE_HIRE");

		assertThat(jdbc.sql("SELECT project_id IS NOT NULL FROM employee WHERE id = :id").param("id", ana)
			.query(Boolean.class)
			.single()).isTrue();
	}

	/** A resource already on Baja is a conflict that points to "Editar recurso". */
	@Test
	void rejectsAResourceAlreadyOnBaja() {
		post(ADMIN, ana, body(0, "\"2026-11-28\"", resignation)).expectStatus().isOk();

		post(ADMIN, ana, body(1, "\"2026-11-29\"", resignation)).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("RESOURCE_TERMINATED")
			.jsonPath("$.title").isEqualTo("El recurso ya está de Baja");
	}

	/** Someone saved Ana after the detail was read: 409 with the current version, and nothing changes. */
	@Test
	void rejectsAStaleVersion() {
		jdbc.sql("UPDATE employee SET version = 2 WHERE id = :id").param("id", ana).update();

		post(ADMIN, ana, body(0, "\"2026-11-28\"", resignation)).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("CONCURRENT_MODIFICATION")
			.jsonPath("$.currentVersion").isEqualTo(2);
	}

	/**
	 * Only the Operations administrator can register a departure.
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		post(role, ana, body(0, "\"2026-11-28\"", resignation)).expectStatus()
			.isForbidden()
			.expectBody()
			.jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** Without a token nothing is changed; an unknown resource is not found. */
	@Test
	void requiresATokenAndAnExistingResource() {
		client.post()
			.uri(TERMINATION, ana)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(0, "\"2026-11-28\"", resignation))
			.exchange()
			.expectStatus()
			.isUnauthorized();
		post(ADMIN, 999_999_999, body(0, "\"2026-11-28\"", resignation)).expectStatus().isNotFound();
	}

	private RestTestClient.ResponseSpec post(String token, long id, String body) {
		return client.post()
			.uri(TERMINATION, id)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	private static String body(int version, String date, long reasonId) {
		return "{\"version\": " + version + ", \"termination\": {\"date\": " + date + ", \"reasonId\": " + reasonId + "}}";
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, String name, long positionId, Long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, on_probation,
				                      status_id, project_id)
				VALUES (:code, :name, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06', false,
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project)
				RETURNING id""")
			.param("code", "TR" + code)
			.param("name", name)
			.param("position", positionId)
			.param("project", project, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
