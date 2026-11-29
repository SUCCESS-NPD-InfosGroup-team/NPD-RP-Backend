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
 * "Quitar del proyecto" (HU-08 CA-06) through the API: what each person loses and keeps, the row errors,
 * the stale version, security and the unknown project.
 * <p>
 * Ana and Beto are on Core QA with a lead, role, end date, client contact and laptop; Carla is on Comercial.
 * The requests commit, so each test cleans up.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class RemoveMembersControllerTest {

	private static final String REMOVAL = "/api/v1/planner/projects/{projectId}/members/removal";

	private static final String ADMIN = "operations-administrator";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	private long coreId;

	private long ana;

	private long beto;

	private long carla;

	/** The projects and the people of the class comment. */
	@BeforeEach
	void createPeople() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('RM Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('RM BANCO') RETURNING id");
		coreId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'RM Core QA') RETURNING id");
		long comercialId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'RM Comercial') RETURNING id");
		jdbc.sql("INSERT INTO client_role (name) VALUES ('RM QA')").update();
		long lead = insertEmployee("1", "Lidia Lead", positionId, null);
		ana = insertEmployee("2", "Ana Abrego", positionId, coreId);
		beto = insertEmployee("3", "Beto Batista", positionId, coreId);
		carla = insertEmployee("4", "Carla Castro", positionId, comercialId);
		jdbc.sql("""
				UPDATE employee SET leader_id = :lead, project_end_date = DATE '2027-06-30', client_contact_email = 'jefe@banco.com',
				       client_role_id = (SELECT id FROM client_role WHERE name = 'RM QA'),
				       equipment_provider_id = (SELECT id FROM equipment_provider WHERE code = 'INFOS')
				WHERE id IN (:ids)""")
			.param("lead", lead)
			.param("ids", List.of(ana, beto))
			.update();
	}

	/** Leaves the database as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'RM%'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'RM %'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'RM %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'RM %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'RM %'").update();
	}

	/** Ana and Beto become «Sin proyecto»: project data cleared, laptop kept, and the change audited. */
	@Test
	void removesThePeople() {
		post(ADMIN, coreId, body(member(ana, 0), member(beto, 0))).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.project.name").isEqualTo("RM Core QA")
			.jsonPath("$.removed").isEqualTo(2)
			.jsonPath("$.members[0].id").isEqualTo(ana)
			.jsonPath("$.members[1].version").isEqualTo(1);

		assertThat(jdbc.sql("""
				SELECT count(*) FROM employee WHERE id IN (:ids) AND project_id IS NULL AND leader_id IS NULL
				  AND client_role_id IS NULL AND project_end_date IS NULL AND client_contact_email IS NULL
				  AND equipment_provider_id IS NOT NULL""")
			.param("ids", List.of(ana, beto))
			.query(Long.class)
			.single()).isEqualTo(2);
		assertThat(jdbc.sql("""
				SELECT old_value FROM audit_log
				WHERE entity_type = 'employee' AND entity_id = :id AND field = 'assignment.project' AND new_value IS NULL""")
			.param("id", ana)
			.query(String.class)
			.list()).containsExactly("RM Core QA");
	}

	/** Every wrong row is reported with its person and position, and nobody leaves the project. */
	@Test
	void reportsTheRowErrors() {
		post(ADMIN, coreId, body(member(ana, 0), member(carla, 0), member(ana, 0), member(999_999_999, 0)))
			.expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[*].code").isEqualTo(List.of("NOT_IN_PROJECT", "DUPLICATED", "UNKNOWN_ID"))
			.jsonPath("$.errors[*].index").isEqualTo(List.of(1, 2, 3))
			.jsonPath("$.errors[0].employeeId").isEqualTo(carla)
			.jsonPath("$.errors[0].message").isEqualTo("No está en este proyecto.");
		assertThat(jdbc.sql("SELECT count(*) FROM employee WHERE project_id = :core").param("core", coreId)
			.query(Long.class)
			.single()).isEqualTo(2);
	}

	/** Someone saved Beto after the list was read: 409 with him in {@code members}. */
	@Test
	void rejectsAStaleVersion() {
		jdbc.sql("UPDATE employee SET version = 2 WHERE id = :id").param("id", beto).update();

		post(ADMIN, coreId, body(member(ana, 0), member(beto, 0))).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("CONCURRENT_MODIFICATION")
			.jsonPath("$.members[0].employeeId").isEqualTo(beto)
			.jsonPath("$.members[0].index").isEqualTo(1)
			.jsonPath("$.members[0].currentVersion").isEqualTo(2);
	}

	/**
	 * Only the Operations administrator can remove people.
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		post(role, coreId, body(member(ana, 0))).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** Without a token nothing is changed; an unknown project is not found. */
	@Test
	void requiresATokenAndAnExistingProject() {
		client.post()
			.uri(REMOVAL, coreId)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(member(ana, 0)))
			.exchange()
			.expectStatus()
			.isUnauthorized();
		post(ADMIN, 999_999_999, body(member(ana, 0))).expectStatus().isNotFound();
	}

	private RestTestClient.ResponseSpec post(String token, long projectId, String body) {
		return client.post()
			.uri(REMOVAL, projectId)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	private static String body(String... members) {
		return "{\"members\": [" + String.join(", ", members) + "]}";
	}

	private static String member(long id, int version) {
		return "{\"employeeId\": " + id + ", \"version\": " + version + "}";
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
			.param("code", "RM" + code)
			.param("name", name)
			.param("position", positionId)
			.param("project", project, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
