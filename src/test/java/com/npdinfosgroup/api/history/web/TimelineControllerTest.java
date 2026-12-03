package com.npdinfosgroup.api.history.web;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.evaluation;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.incident;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.initialRole;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.recognition;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * A collaborator's timeline and its summary (HU-05), end to end: the answers, the filters, the roles
 * that see them and the errors.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class TimelineControllerTest {

	private static final String TIMELINE = "/api/v1/history/resources/{id}/timeline";

	private static final String SUMMARY = TIMELINE + "/summary";

	private static final String ADMIN = "operations-administrator";

	private static final String SALES = "customer-success";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private HistoryEntryRepository repository;

	private long employeeId;

	/** A collaborator hired on 4 Nov 2024 with four entries over two years. */
	@BeforeEach
	void writeHistory() {
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('TL Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id)
				VALUES ('TL-1', 'Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position, 3,
				        DATE '2024-11-04', (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""").param("position", positionId).query(Long.class).single();
		short talentReviewId = jdbc.sql("SELECT min(id) FROM talent_review").query(Short.class).single();
		repository.save(initialRole(employeeId, LocalDate.of(2024, 11, 4), 3));
		repository.save(evaluation(employeeId, LocalDate.of(2025, 1, 28), EvaluationKind.PROBATION, talentReviewId, 3));
		repository.save(incident(employeeId, LocalDate.of(2026, 2, 10), IncidentSeverity.MEDIUM));
		repository.save(recognition(employeeId, LocalDate.of(2026, 6, 20)));
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code = 'TL-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'TL Analista'").update();
	}

	/** Without filters: every entry newest first, the default range, the counts and one detail per entry. */
	@Test
	void returnsTheWholeTimeline() {
		get(ADMIN, TIMELINE).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.items[*].type").isEqualTo(List.of("RECOGNITION", "INCIDENT", "EVALUATION", "ROLE_CHANGE"))
			.jsonPath("$.items[0].title").isEqualTo("Reconocimiento interno NPD")
			.jsonPath("$.items[0].loggedBy").isEqualTo("operations-administrator.user")
			.jsonPath("$.items[0].evaluation").isEmpty()
			.jsonPath("$.items[1].incident.severity").isEqualTo("MEDIUM")
			.jsonPath("$.items[2].evaluation.kind").isEqualTo("PROBATION")
			.jsonPath("$.items[2].evaluation.talentReview.name").isNotEmpty()
			.jsonPath("$.items[3].roleChange.initial").isEqualTo(true)
			.jsonPath("$.range.from").isEqualTo("2024-11-04")
			.jsonPath("$.counts.all").isEqualTo(4)
			.jsonPath("$.counts.roleChange").isEqualTo(1)
			.jsonPath("$.page.totalElements").isEqualTo(4)
			.jsonPath("$.page.size").isEqualTo(25);
	}

	/** Type and range reach the service; the counts follow the range, not the type. */
	@Test
	void appliesTheFilters() {
		get(SALES, TIMELINE + "?type=RECOGNITION&from=2026-01-01&to=2026-12-31").expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.items[*].type").isEqualTo(List.of("RECOGNITION"))
			.jsonPath("$.range.to").isEqualTo("2026-12-31")
			.jsonPath("$.counts.all").isEqualTo(2)
			.jsonPath("$.counts.incident").isEqualTo(1);
	}

	/** The summary of the whole history, for Sales / Customer Success too. */
	@Test
	void returnsTheSummary() {
		get(SALES, SUMMARY).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.probationEvaluation.done").isEqualTo(true)
			.jsonPath("$.probationEvaluation.dueDate").isEqualTo("2025-02-02")
			.jsonPath("$.lastEvaluation.rating").isEqualTo(3)
			.jsonPath("$.evaluations.probation").isEqualTo(1)
			.jsonPath("$.recognitions.lastDate").isEqualTo("2026-06-20")
			.jsonPath("$.incidents.lastSeverity").isEqualTo("MEDIUM")
			.jsonPath("$.currentRole.level").isEqualTo(3)
			.jsonPath("$.currentRole.since").isEqualTo("2024-11-04");
	}

	/**
	 * Guest (and the NPD leads, who do not use the platform) cannot see a history.
	 *
	 * @param role realm role used as the token
	 */
	@ParameterizedTest
	@ValueSource(strings = { "guest", "npd-leader" })
	void forbidsTheOtherRoles(String role) {
		get(role, TIMELINE).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
		get(role, SUMMARY).expectStatus().isForbidden();
	}

	/** Without a valid token nothing is read. */
	@Test
	void requiresAValidToken() {
		client.get().uri(TIMELINE, employeeId).exchange().expectStatus().isUnauthorized();
		get(TestSecurityConfiguration.INVALID_TOKEN, SUMMARY).expectStatus().isUnauthorized();
	}

	/** An unknown collaborator is a 404 on both endpoints. */
	@Test
	void answersNotFoundForAnUnknownCollaborator() {
		client.get().uri(TIMELINE, 999_999_999).header(AUTHORIZATION, "Bearer " + ADMIN).exchange()
			.expectStatus().isNotFound()
			.expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
		client.get().uri(SUMMARY, 999_999_999).header(AUTHORIZATION, "Bearer " + ADMIN).exchange()
			.expectStatus().isNotFound();
	}

	/** An unknown type or a malformed date is a bad request; "Hasta" before "Desde" is an error on {@code to}. */
	@Test
	void rejectsBadParameters() {
		get(ADMIN, TIMELINE + "?type=NOTE").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("INVALID_REQUEST");
		get(ADMIN, TIMELINE + "?from=2026-13-01").expectStatus().isBadRequest();
		get(ADMIN, TIMELINE + "?from=2026-10-02&to=2026-10-01").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("to")
			.jsonPath("$.errors[0].message").isEqualTo("La fecha «Hasta» no puede ser anterior a «Desde».");
	}

	private RestTestClient.ResponseSpec get(String token, String uri) {
		return client.get().uri(uri, employeeId).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

}
