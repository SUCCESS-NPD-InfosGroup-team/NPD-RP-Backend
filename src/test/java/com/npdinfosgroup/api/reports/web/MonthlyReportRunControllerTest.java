package com.npdinfosgroup.api.reports.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.YearMonth;
import java.time.ZoneId;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The manual generation of a month in dev mode (SCRUM-265 design, API 4): it answers the generated month, only
 * to the Operations administrator, and only for a month of the selector.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "app.dev-mode=true")
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class MonthlyReportRunControllerTest {

	private static final String ADMIN = "operations-administrator";

	private final String current = YearMonth.now(ZoneId.of("America/Bogota")).toString();

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the reports of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM monthly_report").update();
	}

	/** The current month, still open, is generated now and answered as the detail returns it. */
	@Test
	void generatesTheCurrentMonth() {
		generate(current, ADMIN).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.period").isEqualTo(current)
			.jsonPath("$.status").isEqualTo("GENERATED")
			.jsonPath("$.total").isNumber()
			.jsonPath("$.series.length()").isEqualTo(12);
	}

	/** A future month is 404, and every other role gets 403. */
	@Test
	void refusesOtherMonthsAndRoles() {
		generate("2999-01", ADMIN).expectStatus().isNotFound();
		generate(current, "npd-leader").expectStatus().isForbidden();
	}

	private RestTestClient.ResponseSpec generate(String period, String token) {
		return client.post().uri("/api/v1/reports/monthly/" + period + "/generation")
			.header(AUTHORIZATION, "Bearer " + token)
			.exchange();
	}

}
