package com.npdinfosgroup.api.notifications.web;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The manual run of the notices in dev mode (SCRUM-27 design, Decision 5), end to end: the JSON the E2E
 * tests read and who can call it. What each rule sends is tested with the rule (e.g. SCRUM-194), so here
 * only the shape of the answer is checked: the log sender never fails, so nothing is pending or failed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "app.dev-mode=true")
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeRunControllerTest {

	private static final String RUNS = "/api/v1/notifications/runs";

	@Autowired
	private RestTestClient client;

	/** The Operations administrator runs today's notices and gets the counts. */
	@Test
	void runsTodaysNotices() {
		post(RUNS, "operations-administrator").expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.recorded").isNumber()
			.jsonPath("$.sent").isNumber()
			.jsonPath("$.pending").isEqualTo(0)
			.jsonPath("$.failed").isEqualTo(0);
	}

	/** It can run as another day, and rejects a malformed date. */
	@Test
	void runsAsAnotherDay() {
		post(RUNS + "?date=2027-01-15", "operations-administrator").expectStatus().isOk();
		post(RUNS + "?date=15/01/2027", "operations-administrator").expectStatus().isBadRequest();
	}

	/** Only the Operations administrator; without a token or with an invalid one it is refused. */
	@Test
	void onlyTheOperationsAdministrator() {
		post(RUNS, "guest").expectStatus().isForbidden();
		post(RUNS, "customer-success").expectStatus().isForbidden();
		post(RUNS, "npd-leader").expectStatus().isForbidden();
		post(RUNS, TestSecurityConfiguration.INVALID_TOKEN).expectStatus().isUnauthorized();
		client.post().uri(RUNS).exchange().expectStatus().isUnauthorized();
	}

	private RestTestClient.ResponseSpec post(String uri, String token) {
		return client.post().uri(uri).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

}
