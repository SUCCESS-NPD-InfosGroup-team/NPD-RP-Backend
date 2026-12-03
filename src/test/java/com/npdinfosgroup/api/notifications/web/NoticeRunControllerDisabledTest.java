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
 * Outside dev mode (production on Railway) the manual run of the notices does not exist (SCRUM-27
 * design, Decision 5).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeRunControllerDisabledTest {

	@Autowired
	private RestTestClient client;

	/** Even the Operations administrator gets 404. */
	@Test
	void doesNotExistOutsideDevMode() {
		client.post()
			.uri("/api/v1/notifications/runs")
			.header(AUTHORIZATION, "Bearer operations-administrator")
			.exchange()
			.expectStatus()
			.isNotFound();
	}

}
