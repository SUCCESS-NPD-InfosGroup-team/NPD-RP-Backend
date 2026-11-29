package com.npdinfosgroup.api.planner.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.sql.Types;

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
 * "Agregar colaboradores" (HU-08 CA-02 to CA-05) through the API: the summary, the row errors, the stale
 * version, security and the unknown project.
 * <p>
 * Core QA is the target; Ana has no project, Beto is on Comercial, Lidia is an NPD lead and Pedro is on
 * Baja. The requests commit, so each test cleans up.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class AssignMembersControllerTest {

	private static final String MEMBERS = "/api/v1/planner/projects/{projectId}/members";

	private static final String ADMIN = "operations-administrator";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	private long coreId;

	private long ana;

	private long beto;

	private long lidia;

	private long pedro;

	/** The projects and the people of the class comment. */
	@BeforeEach
	void createPeople() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('AM Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('AM BANCO') RETURNING id");
		coreId = insert("INSERT INTO project (client_id, name, contract_end_date) VALUES (" + clientId
				+ ", 'AM Core QA', DATE '2027-03-31') RETURNING id");
		long comercialId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'AM Comercial') RETURNING id");
		lidia = insertEmployee("1", "Lidia Lead", positionId, "ACTIVO", null);
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE id = :id").param("id", lidia).update();
		ana = insertEmployee("2", "Ana Abrego", positionId, "ACTIVO", null);
		beto = insertEmployee("3", "Beto Batista", positionId, "ACTIVO", comercialId);
		pedro = insertEmployee("4", "Pedro Salida", positionId, "BAJA", null);
	}

	/** Leaves the database as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'AM%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'AM %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'AM %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'AM %'").update();
	}

	/** Ana is added and Beto is moved: 200 with the counts, each person and its new version. */
	@Test
	void assignsThePeople() {
		post(ADMIN, coreId, body(member(ana, 0), member(beto, 0))).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.project.name").isEqualTo("AM Core QA")
			.jsonPath("$.client.name").isEqualTo("AM BANCO")
			.jsonPath("$.assigned").isEqualTo(2)
			.jsonPath("$.added").isEqualTo(1)
			.jsonPath("$.moved").isEqualTo(1)
			.jsonPath("$.members[0].previousProject").doesNotExist()
			.jsonPath("$.members[0].endDate").isEqualTo("2027-03-31")
			.jsonPath("$.members[1].previousProject.name").isEqualTo("AM Comercial")
			.jsonPath("$.members[1].version").isEqualTo(1);
	}

	/** A person on Baja makes the whole request fail, with the row marked and a Spanish message. */
	@Test
	void reportsTheRowErrors() {
		post(ADMIN, coreId, body(member(ana, 0), member(pedro, 0))).expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("employeeId")
			.jsonPath("$.errors[0].code").isEqualTo("TERMINATED")
			.jsonPath("$.errors[0].employeeId").isEqualTo(pedro)
			.jsonPath("$.errors[0].index").isEqualTo(1)
			.jsonPath("$.errors[0].message").isEqualTo("Está de baja: no se puede asignar a un proyecto.");
		post(ADMIN, coreId, "{\"members\": []}").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].message").isEqualTo("Elige al menos una persona.");
	}

	/** Someone saved Beto after the list was read: 409 with him in {@code members}. */
	@Test
	void rejectsAStaleVersion() {
		jdbc.sql("UPDATE employee SET version = 3 WHERE id = :id").param("id", beto).update();

		post(ADMIN, coreId, body(member(ana, 0), member(beto, 0))).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("CONCURRENT_MODIFICATION")
			.jsonPath("$.members[0].employeeId").isEqualTo(beto)
			.jsonPath("$.members[0].index").isEqualTo(1)
			.jsonPath("$.members[0].currentVersion").isEqualTo(3);
	}

	/**
	 * Only the Operations administrator can assign.
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		post(role, coreId, body(member(ana, 0))).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** Without a token nothing is saved; an unknown project is not found. */
	@Test
	void requiresATokenAndAnExistingProject() {
		client.post()
			.uri(MEMBERS, coreId)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(member(ana, 0)))
			.exchange()
			.expectStatus()
			.isUnauthorized();
		post(ADMIN, 999_999_999, body(member(ana, 0))).expectStatus()
			.isNotFound()
			.expectBody()
			.jsonPath("$.code").isEqualTo("NOT_FOUND");
	}

	private RestTestClient.ResponseSpec post(String token, long projectId, String body) {
		return client.post()
			.uri(MEMBERS, projectId)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	/** A request with Lidia as the shared lead. */
	private String body(String... members) {
		return "{\"defaults\": {\"leaderId\": " + lidia + "}, \"members\": [" + String.join(", ", members) + "]}";
	}

	private static String member(long id, int version) {
		return "{\"employeeId\": " + id + ", \"version\": " + version + "}";
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, String name, long positionId, String status, Long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, on_probation,
				                      status_id, project_id)
				VALUES (:code, :name, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06', false,
				        (SELECT id FROM resource_status WHERE code = :status), :project)
				RETURNING id""")
			.param("code", "AM" + code)
			.param("name", name)
			.param("position", positionId)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
