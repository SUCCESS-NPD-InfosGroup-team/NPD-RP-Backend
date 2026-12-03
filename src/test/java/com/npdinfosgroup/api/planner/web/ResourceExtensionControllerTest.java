package com.npdinfosgroup.api.planner.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.LocalDate;
import java.time.ZoneId;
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
 * "Extender fecha final" from the resource detail (HU-12) through the API: the record it leaves, the
 * errors, the resource that is not pending, the stale version and security.
 * <p>
 * Lidia leads Ana and Beto on Core QA. Ana's end date passed a week ago (Pendiente de confirmación);
 * Beto's has not passed yet (Asignado). The requests commit, so each test cleans up.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class ResourceExtensionControllerTest {

	private static final String EXTENSION = "/api/v1/planner/resources/{id}/end-date-extension";

	private static final String ADMIN = "operations-administrator";

	/**
	 * Today in the business time zone, like the application clock (ClockConfig). The JVM zone of CI is UTC: from
	 * 19:00 in Bogota it is already tomorrow there, and "yesterday" would be today for the application.
	 */
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");

	private final LocalDate newEnd = LocalDate.now(BUSINESS_ZONE).plusMonths(3);

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	private long ana;

	private long beto;

	/** The project and the people of the class comment. */
	@BeforeEach
	void createPeople() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('TX Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('TX BANCO') RETURNING id");
		long coreId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'TX Core QA') RETURNING id");
		long lidia = insertEmployee("1", "Lidia Lead", positionId, null);
		ana = insertEmployee("2", "Ana Abrego", positionId, coreId);
		beto = insertEmployee("3", "Beto Batista", positionId, coreId);
		jdbc.sql("""
				UPDATE employee SET leader_id = :lead,
				       project_end_date = CASE WHEN id = :ana THEN current_date - 7 ELSE current_date + 30 END
				WHERE id IN (:ana, :beto)""")
			.param("lead", lidia)
			.param("ana", ana)
			.param("beto", beto)
			.update();
	}

	/** Leaves the database as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'TX%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'TX%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'TX %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'TX %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'TX %'").update();
	}

	/** Ana's new date is saved, she is Asignado again on the same project and the change is audited. */
	@Test
	void extendsTheEndDate() {
		post(ADMIN, ana, body(0, "\"" + newEnd + "\"", false)).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.situation.code").isEqualTo("ASIGNADO")
			.jsonPath("$.assignment.endDate").isEqualTo(newEnd.toString())
			.jsonPath("$.assignment.indefinite").isEqualTo(false)
			.jsonPath("$.assignment.project.name").isEqualTo("TX Core QA")
			.jsonPath("$.assignment.leader.name").isEqualTo("Lidia Lead")
			.jsonPath("$.status.code").isEqualTo("ACTIVO")
			.jsonPath("$.version").isEqualTo(1)
			.jsonPath("$.updatedBy").isEqualTo(TestSecurityConfiguration.usernameOf(ADMIN));

		assertThat(jdbc.sql("SELECT field FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", ana)
			.query(String.class)
			.list()).containsExactly("assignment.endDate");
	}

	/** "Indefinido" leaves no end date, and the audit says so. */
	@Test
	void extendsWithoutEndDate() {
		post(ADMIN, ana, body(0, "null", true)).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.situation.code").isEqualTo("ASIGNADO")
			.jsonPath("$.assignment.indefinite").isEqualTo(true)
			.jsonPath("$.assignment.endDate").doesNotExist();

		assertThat(jdbc.sql("SELECT new_value FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", ana)
			.query(String.class)
			.single()).isEqualTo("Indefinido");
	}

	/** Missing data, a past date and a date with "Indefinido" are reported, and nothing changes. */
	@Test
	void reportsEveryInvalidField() {
		post(ADMIN, ana, "{}").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[*].field").isEqualTo(List.of("endDate", "version"))
			.jsonPath("$.errors[*].code").isEqualTo(List.of("REQUIRED", "REQUIRED"));
		post(ADMIN, ana, body(0, "\"" + LocalDate.now(BUSINESS_ZONE).minusDays(1) + "\"", false)).expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].code").isEqualTo("DATE_IN_PAST");
		post(ADMIN, ana, body(0, "\"" + newEnd + "\"", true)).expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].code").isEqualTo("CONFLICTING_VALUES");

		assertThat(jdbc.sql("SELECT project_end_date < current_date FROM employee WHERE id = :id").param("id", ana)
			.query(Boolean.class)
			.single()).isTrue();
	}

	/** Beto's date has not passed: it is changed in "Editar recurso". */
	@Test
	void rejectsAResourceThatIsNotPending() {
		post(ADMIN, beto, body(0, "\"" + newEnd + "\"", false)).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("NOT_PENDING_CONFIRMATION")
			.jsonPath("$.title").isEqualTo("La fecha final no está vencida");
	}

	/** Someone saved Ana after the detail was read: 409 with the current version. */
	@Test
	void rejectsAStaleVersion() {
		jdbc.sql("UPDATE employee SET version = 2 WHERE id = :id").param("id", ana).update();

		post(ADMIN, ana, body(0, "\"" + newEnd + "\"", false)).expectStatus()
			.isEqualTo(409)
			.expectBody()
			.jsonPath("$.code").isEqualTo("CONCURRENT_MODIFICATION")
			.jsonPath("$.currentVersion").isEqualTo(2);
	}

	/**
	 * Only the Operations administrator can extend an end date.
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		post(role, ana, body(0, "\"" + newEnd + "\"", false)).expectStatus()
			.isForbidden()
			.expectBody()
			.jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** Without a token nothing is changed; an unknown resource is not found. */
	@Test
	void requiresATokenAndAnExistingResource() {
		client.post()
			.uri(EXTENSION, ana)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body(0, "\"" + newEnd + "\"", false))
			.exchange()
			.expectStatus()
			.isUnauthorized();
		post(ADMIN, 999_999_999, body(0, "\"" + newEnd + "\"", false)).expectStatus().isNotFound();
	}

	private RestTestClient.ResponseSpec post(String token, long id, String body) {
		return client.post()
			.uri(EXTENSION, id)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	private static String body(int version, String endDate, boolean indefinite) {
		return "{\"version\": " + version + ", \"endDate\": " + endDate + ", \"indefinite\": " + indefinite + "}";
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
			.param("code", "TX" + code)
			.param("name", name)
			.param("position", positionId)
			.param("project", project, java.sql.Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
