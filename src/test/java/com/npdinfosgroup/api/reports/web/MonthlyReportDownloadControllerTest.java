package com.npdinfosgroup.api.reports.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The record of a monthly report download (SCRUM-105, CA-03) through the API: the audit log keeps who, when,
 * the month and the format, only for a generated month and only for the Operations administrator.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class MonthlyReportDownloadControllerTest {

	private static final String ADMIN = "operations-administrator";

	private final String current = YearMonth.now(ZoneId.of("America/Bogota")).toString();

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'monthly_report'").update();
		jdbc.sql("DELETE FROM monthly_report").update();
	}

	/** Each download of a generated month leaves its user, moment, month and format in the audit log. */
	@Test
	void recordsTheDownloadOfAGeneratedMonth() {
		long report = insertGeneratedReport(current);

		download(current, ADMIN, "{\"format\":\"XLSX\"}").expectStatus().isNoContent();
		download(current, ADMIN, "{\"format\":\"PDF\"}").expectStatus().isNoContent();

		List<String> rows = jdbc.sql("""
				SELECT action || ' ' || field || '=' || new_value || ' by ' || actor
				FROM audit_log WHERE entity_type = 'monthly_report' AND entity_id = :report
				ORDER BY id""")
			.param("report", report)
			.query(String.class)
			.list();
		String actor = TestSecurityConfiguration.usernameOf(ADMIN);
		assertThat(rows).containsExactly("DOWNLOAD period=" + current + " by " + actor,
				"DOWNLOAD format=XLSX by " + actor, "DOWNLOAD period=" + current + " by " + actor,
				"DOWNLOAD format=PDF by " + actor);
		assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'monthly_report' "
				+ "AND occurred_at IS NOT NULL AND old_value IS NULL").query(Long.class).single()).isEqualTo(4);
	}

	/** A missing or unknown format is 400 and records nothing. */
	@Test
	void refusesAnUnknownFormat() {
		insertGeneratedReport(current);

		download(current, ADMIN, "{\"format\":\"CSV\"}").expectStatus().isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("format")
			.jsonPath("$.errors[0].code").isEqualTo("UNKNOWN_VALUE");
		download(current, ADMIN, "{}").expectStatus().isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].code").isEqualTo("REQUIRED");
		assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'monthly_report'")
			.query(Long.class)
			.single()).isZero();
	}

	/** A month not generated is 404, a bad month 400, and every other role gets 403. */
	@Test
	void refusesMonthsNotGeneratedAndOtherRoles() {
		download(current, ADMIN, "{\"format\":\"PDF\"}").expectStatus().isNotFound();
		download("2026-13", ADMIN, "{\"format\":\"PDF\"}").expectStatus().isBadRequest();
		insertGeneratedReport(current);
		download(current, "npd-leader", "{\"format\":\"PDF\"}").expectStatus().isForbidden();
		download(current, "customer-success", "{\"format\":\"PDF\"}").expectStatus().isForbidden();
	}

	private long insertGeneratedReport(String period) {
		return jdbc.sql("""
				INSERT INTO monthly_report (period, status, generated_at, first_report, total, hire_count,
				    departure_count, attempts, last_attempt_at)
				VALUES (:period::date, 'GENERATED', now(), true, 3, 0, 1, 1, now()) RETURNING id""")
			.param("period", period + "-01")
			.query(Long.class)
			.single();
	}

	private RestTestClient.ResponseSpec download(String period, String token, String body) {
		return client.post().uri("/api/v1/reports/monthly/" + period + "/downloads")
			.header(AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange();
	}

}
