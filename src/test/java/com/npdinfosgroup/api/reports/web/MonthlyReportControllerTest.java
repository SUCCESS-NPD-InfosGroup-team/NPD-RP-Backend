package com.npdinfosgroup.api.reports.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.reports.service.MonthlyReportRunService;
import org.junit.jupiter.api.AfterEach;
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
 * The monthly report through the API (SCRUM-265), end to end: the current month generated with a hire-free
 * first report and one departure read from the audit log, then the months, the detail, the movements with
 * their labels, the errors and who can read it. Outside dev mode the manual generation does not exist. The rules are tested in
 * {@code MonthlyReportGeneratorTest}, {@code MonthlyReportQueryServiceTest} and {@code ProjectExitQueryTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class MonthlyReportControllerTest {

	private static final String MONTHLY = "/api/v1/reports/monthly";

	private static final String ADMIN = "operations-administrator";

	private final String current = YearMonth.now(ZoneId.of("America/Bogota")).toString();

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private MonthlyReportRunService runService;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM monthly_report").update();
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee' AND entity_id IN "
				+ "(SELECT id FROM employee WHERE code LIKE 'MC-%')").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'MC-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'MC %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'MC %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'MC %'").update();
	}

	/**
	 * One person on a project and one removed from it this month: the generation counts the first, finds the
	 * removal as a departure, and the three GET endpoints read the same month.
	 */
	@Test
	void generatesAndReadsTheCurrentMonth() {
		long position = insert("INSERT INTO job_position (name) VALUES ('MC Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('MC TIGO') RETURNING id");
		long project = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'MC Tigo') RETURNING id");
		insertEmployee("MC-1", position, project);
		long removed = insertEmployee("MC-2", position, null);
		auditRow(removed, "assignment.project", "MC Tigo");
		auditRow(removed, "assignment.client", "MC TIGO");
		auditRow(removed, "assignment.leader", "MC Líder");

		runService.run(YearMonth.parse(current));

		get(MONTHLY, ADMIN).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.items[0].period").isEqualTo(current)
			.jsonPath("$.items[0].status").isEqualTo("GENERATED")
			.jsonPath("$.page.size").isEqualTo(12);
		get(MONTHLY + "/" + current, ADMIN).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.status").isEqualTo("GENERATED")
			.jsonPath("$.firstReport").isEqualTo(true)
			.jsonPath("$.hires").isEqualTo(0)
			.jsonPath("$.netChange").isNumber()
			.jsonPath("$.nextAttemptAt").isEmpty()
			.jsonPath("$.series.length()").isEqualTo(12)
			.jsonPath("$.series[11].period").isEqualTo(current);
		get(MONTHLY + "/" + current + "/movements", ADMIN).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.page.size").isEqualTo(25)
			.jsonPath("$.items[?(@.employee.employeeNumber == 'MC-2')].type").isEqualTo(List.of("DEPARTURE"))
			.jsonPath("$.items[?(@.employee.employeeNumber == 'MC-2')].reason.label")
			.isEqualTo(List.of("Quitado del proyecto"))
			.jsonPath("$.items[?(@.employee.employeeNumber == 'MC-2')].client").isEqualTo(List.of("MC TIGO"))
			.jsonPath("$.items[?(@.employee.employeeNumber == 'MC-2')].npdLead").isEqualTo(List.of("MC Líder"));
	}

	/** A month not generated answers its status and when it will be generated; it has no movements. */
	@Test
	void readsAMonthNotGeneratedYet() {
		get(MONTHLY + "/" + current, ADMIN).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.status").isEqualTo("NOT_GENERATED")
			.jsonPath("$.total").isEmpty()
			.jsonPath("$.nextAttemptAt").isNotEmpty();
		get(MONTHLY + "/" + current + "/movements", ADMIN).expectStatus().isNotFound()
			.expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
	}

	/** A month that is not {@code yyyy-MM} is 400; a future month is 404. */
	@Test
	void refusesInvalidMonths() {
		get(MONTHLY + "/2026-13", ADMIN).expectStatus().isBadRequest()
			.expectBody().jsonPath("$.code").isEqualTo("INVALID_REQUEST");
		get(MONTHLY + "/2999-01", ADMIN).expectStatus().isNotFound()
			.expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
	}

	/** CA-03: every other role gets 403, also when the report URL is opened directly. */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		get(MONTHLY, role).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
		get(MONTHLY + "/" + current, role).expectStatus().isForbidden();
		get(MONTHLY + "/" + current + "/movements", role).expectStatus().isForbidden();
	}

	/** Outside dev mode (production) the manual generation does not exist. */
	@Test
	void hasNoManualGenerationOutsideDevMode() {
		client.post().uri(MONTHLY + "/" + current + "/generation").header(AUTHORIZATION, "Bearer " + ADMIN).exchange()
			.expectStatus().isNotFound();
	}

	/** Without a token, 401. */
	@Test
	void requiresAToken() {
		client.get().uri(MONTHLY).exchange().expectStatus().isUnauthorized().expectBody().jsonPath("$.code")
			.isEqualTo("UNAUTHORIZED");
	}

	private RestTestClient.ResponseSpec get(String uri, String token) {
		return client.get().uri(uri).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

	private void auditRow(long employee, String field, String oldValue) {
		jdbc.sql("""
				INSERT INTO audit_log (entity_type, entity_id, action, field, old_value, new_value, actor, occurred_at)
				VALUES ('employee', :id, 'UPDATE', :field, :old, NULL, 'tester', :at)""")
			.param("id", employee)
			.param("field", field)
			.param("old", oldValue)
			.param("at", Timestamp.from(startOfMonthPlusAMinute()))
			.update();
	}

	private Instant startOfMonthPlusAMinute() {
		return YearMonth.parse(current).atDay(1).atStartOfDay(ZoneId.of("America/Bogota")).toInstant().plusSeconds(60);
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, long position, Long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id, project_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project)
				RETURNING id""")
			.param("code", code)
			.param("position", position)
			.param("project", project, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
