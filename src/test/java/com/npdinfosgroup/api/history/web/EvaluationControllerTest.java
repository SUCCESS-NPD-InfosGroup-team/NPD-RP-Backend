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
 * "Registrar evaluación" (SCRUM-249), end to end: the saved entry and its kind, the roles that can log and
 * read it, and the errors (CA-01 to CA-10).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class EvaluationControllerTest {

	private static final String EVALUATIONS = "/api/v1/history/resources/{id}/evaluations";

	private static final String ADMIN = "operations-administrator";

	private static final String SALES = "customer-success";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private HistoryEntryRepository repository;

	private long employeeId;

	private String valid;

	/** An active collaborator on probation without history entries, and a valid evaluation. */
	@BeforeEach
	void createCollaborator() {
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('EW Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, on_probation)
				VALUES ('EW-1', 'Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2026-10-01', (SELECT id FROM resource_status WHERE code = 'ACTIVO'), true)
				RETURNING id""").param("position", positionId).query(Long.class).single();
		short leader = jdbc.sql("SELECT id FROM talent_review WHERE code = 'FUTURO_LIDER'").query(Short.class).single();
		valid = """
				{"talentReviewId": %d, "rating": 4, "comment": "Se adaptó rápido al equipo.",
				 "feedbackSource": "Coordinación de QA"}""".formatted(leader);
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", employeeId)
			.update();
		jdbc.sql("DELETE FROM employee WHERE code = 'EW-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'EW Analista'").update();
	}

	/** 201 with the card: today's date, the kind the system decides and the author; a date and a kind sent are ignored. */
	@Test
	void logsTheEvaluationWithTodaysDate() {
		String today = LocalDate.now(ZoneId.of("America/Bogota")).toString();

		post(ADMIN, employeeId, valid.replace("{", "{\"date\": \"2020-01-01\", \"kind\": \"ADDITIONAL\", "))
			.expectStatus()
			.isCreated()
			.expectBody()
			.jsonPath("$.type").isEqualTo("EVALUATION")
			.jsonPath("$.date").isEqualTo(today)
			.jsonPath("$.description").isEqualTo("Se adaptó rápido al equipo.")
			.jsonPath("$.evaluation.kind").isEqualTo("PROBATION")
			.jsonPath("$.evaluation.talentReview.name").isEqualTo("Futuro líder")
			.jsonPath("$.evaluation.rating").isEqualTo(4)
			.jsonPath("$.evaluation.feedbackSource").isEqualTo("Coordinación de QA")
			.jsonPath("$.loggedBy").isEqualTo(TestSecurityConfiguration.usernameOf(ADMIN))
			.jsonPath("$.loggedAt").isNotEmpty();
	}

	/**
	 * The comment sent as {@code description}, the name the card returns it with, is saved too (SCRUM-249
	 * CA-09: it was dropped without an error).
	 */
	@Test
	void savesTheCommentSentAsDescription() {
		post(ADMIN, employeeId, valid.replace("\"comment\"", "\"description\""))
			.expectStatus()
			.isCreated()
			.expectBody()
			.jsonPath("$.description").isEqualTo("Se adaptó rápido al equipo.");
		String stored = jdbc.sql("SELECT description FROM history_entry WHERE employee_id = :id")
			.param("id", employeeId)
			.query(String.class)
			.single();
		assertThat(stored).isEqualTo("Se adaptó rápido al equipo.");
	}

	/**
	 * Sales / Customer Success, Guest and NPD leads cannot log, and nothing is saved (CA-05).
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { SALES, "guest", "npd-leader" })
	void forbidsTheOtherRoles(String role) {
		post(role, employeeId, valid).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	/** Without a valid token nothing is logged. */
	@Test
	void requiresAValidToken() {
		client.post().uri(EVALUATIONS, employeeId).contentType(MediaType.APPLICATION_JSON).body(valid).exchange()
			.expectStatus().isUnauthorized();
		post(TestSecurityConfiguration.INVALID_TOKEN, employeeId, valid).expectStatus().isUnauthorized();
	}

	/** Every invalid field at once, with its Spanish message (CA-02). */
	@Test
	void reportsEveryInvalidField() {
		post(ADMIN, employeeId, "{\"talentReviewId\": 32000, \"rating\": 4.5, \"comment\": \"" + "c".repeat(201)
				+ "\", \"feedbackSource\": \"" + "f".repeat(51) + "\"}").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("talentReviewId")
			.jsonPath("$.errors[0].message").isEqualTo("Selecciona un resultado de Talent Review de la lista.")
			.jsonPath("$.errors[1].field").isEqualTo("rating")
			.jsonPath("$.errors[1].message").isEqualTo("La calificación debe ser un número entero de 1 a 5.")
			.jsonPath("$.errors[2].field").isEqualTo("comment")
			.jsonPath("$.errors[2].message").isEqualTo("El comentario puede tener hasta 200 caracteres.")
			.jsonPath("$.errors[3].field").isEqualTo("feedbackSource")
			.jsonPath("$.errors[3].message").isEqualTo("Quién dio la retroalimentación puede tener hasta 50 caracteres.");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	/** Unknown collaborator, malformed body, and a collaborator on Baja (CA-08, CA-10). */
	@Test
	void refusesUnknownMalformedAndTerminated() {
		post(ADMIN, 999_999_999L, valid).expectStatus().isNotFound().expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
		post(ADMIN, employeeId, "{\"talentReviewId\": 2, \"rating\": \"cuatro\"}").expectStatus().isBadRequest()
			.expectBody().jsonPath("$.code").isEqualTo("INVALID_REQUEST");

		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = 'BAJA') WHERE id = :id")
			.param("id", employeeId)
			.update();
		post(ADMIN, employeeId, valid).expectStatus().isEqualTo(409).expectBody()
			.jsonPath("$.code").isEqualTo("COLLABORATOR_TERMINATED");
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	private RestTestClient.ResponseSpec post(String token, Object id, String body) {
		return client.post()
			.uri(EVALUATIONS, id)
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

}
