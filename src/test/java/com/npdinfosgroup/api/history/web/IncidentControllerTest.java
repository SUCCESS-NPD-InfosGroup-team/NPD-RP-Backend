package com.npdinfosgroup.api.history.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.LocalDate;
import java.time.ZoneId;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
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
 * "Registrar incidente" (SCRUM-251), end to end: the saved entry, the roles that can log and read it, and
 * the errors (CA-01 to CA-07).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class IncidentControllerTest {

	private static final String INCIDENTS = "/api/v1/history/resources/{id}/incidents";

	private static final String TIMELINE = "/api/v1/history/resources/{id}/timeline";

	private static final String ADMIN = "operations-administrator";

	private static final String SALES = "customer-success";

	private static final String VALID = """
			{"title": "Ausencia sin aviso", "type": "ATTENDANCE", "severity": "MEDIUM",
			 "description": "Se acordó avisar al líder ante cualquier ausencia."}""";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private HistoryEntryRepository repository;

	private long employeeId;

	/** An active collaborator without history entries. */
	@BeforeEach
	void createCollaborator() {
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('IW Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES ('IW-1', 'Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2024-11-04', (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""").param("position", positionId).query(Long.class).single();
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code = 'IW-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'IW Analista'").update();
	}

	/** 201 with the card: today's date, the codes, the author of the token; a date in the body is ignored. */
	@Test
	void logsTheIncidentWithTodaysDate() {
		String today = LocalDate.now(ZoneId.of("America/Bogota")).toString();

		post(ADMIN, employeeId, VALID.replace("{", "{\"date\": \"2020-01-01\", ")).expectStatus()
			.isCreated()
			.expectBody()
			.jsonPath("$.type").isEqualTo("INCIDENT")
			.jsonPath("$.date").isEqualTo(today)
			.jsonPath("$.title").isEqualTo("Ausencia sin aviso")
			.jsonPath("$.incident.type").isEqualTo("ATTENDANCE")
			.jsonPath("$.incident.severity").isEqualTo("MEDIUM")
			.jsonPath("$.loggedBy").isEqualTo(TestSecurityConfiguration.usernameOf(ADMIN))
			.jsonPath("$.loggedAt").isNotEmpty();
	}

	/** After logging, both reading roles see it in the timeline; Guest cannot read it (CA-04). */
	@Test
	void showsTheIncidentOnlyToTheReadingRoles() {
		post(ADMIN, employeeId, VALID).expectStatus().isCreated();

		for (String reader : new String[] { ADMIN, SALES }) {
			get(reader).expectStatus().isOk().expectBody()
				.jsonPath("$.items[0].type").isEqualTo("INCIDENT")
				.jsonPath("$.items[0].incident.type").isEqualTo("ATTENDANCE")
				.jsonPath("$.counts.incident").isEqualTo(1);
		}
		get("guest").expectStatus().isForbidden();
	}

	/**
	 * Sales / Customer Success, Guest and NPD leads cannot log, and nothing is saved (CA-05).
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { SALES, "guest", "npd-leader" })
	void forbidsTheOtherRoles(String role) {
		post(role, employeeId, VALID).expectStatus()
			.isForbidden()
			.expectBody()
			.jsonPath("$.code").isEqualTo("FORBIDDEN");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	/** Without a valid token nothing is logged. */
	@Test
	void requiresAValidToken() {
		client.post().uri(INCIDENTS, employeeId).contentType(MediaType.APPLICATION_JSON).body(VALID).exchange()
			.expectStatus().isUnauthorized();
		post(TestSecurityConfiguration.INVALID_TOKEN, employeeId, VALID).expectStatus().isUnauthorized();
	}

	/** Every invalid field at once, with its Spanish message (CA-02). */
	@Test
	void reportsEveryInvalidField() {
		post(ADMIN, employeeId, "{\"title\": \"   \", \"type\": \"Asistencia\", \"description\": \"" + "d".repeat(201)
				+ "\"}").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("title")
			.jsonPath("$.errors[0].code").isEqualTo("REQUIRED")
			.jsonPath("$.errors[0].message").isEqualTo("Este dato es obligatorio.")
			.jsonPath("$.errors[1].field").isEqualTo("type")
			.jsonPath("$.errors[1].code").isEqualTo("UNKNOWN_VALUE")
			.jsonPath("$.errors[1].message").isEqualTo("Selecciona un tipo: Asistencia, Conducta, Calidad del trabajo u Otro.")
			.jsonPath("$.errors[2].field").isEqualTo("severity")
			.jsonPath("$.errors[2].message").isEqualTo("Selecciona la severidad.")
			.jsonPath("$.errors[3].field").isEqualTo("description")
			.jsonPath("$.errors[3].message").isEqualTo("La descripción puede tener hasta 200 caracteres.");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	/** Unknown collaborator, malformed id or body, and a collaborator on Baja (CA-06, CA-07). */
	@Test
	void refusesUnknownMalformedAndTerminated() {
		post(ADMIN, 999_999_999L, VALID).expectStatus().isNotFound().expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
		client.post().uri(INCIDENTS, "abc").header(AUTHORIZATION, "Bearer " + ADMIN)
			.contentType(MediaType.APPLICATION_JSON).body(VALID).exchange()
			.expectStatus().isBadRequest();
		post(ADMIN, employeeId, "{not json").expectStatus().isBadRequest().expectBody()
			.jsonPath("$.code").isEqualTo("INVALID_REQUEST");

		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = 'BAJA') WHERE id = :id")
			.param("id", employeeId)
			.update();
		post(ADMIN, employeeId, VALID).expectStatus().isEqualTo(409).expectBody()
			.jsonPath("$.code").isEqualTo("COLLABORATOR_TERMINATED")
			.jsonPath("$.detail").isEqualTo("El colaborador está de Baja: no se pueden registrar entradas en su historial. No se guardó nada.");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	private RestTestClient.ResponseSpec post(String token, Object id, String body) {
		return client.post()
			.uri(INCIDENTS, id)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	private RestTestClient.ResponseSpec get(String token) {
		return client.get().uri(TIMELINE, employeeId).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

}
