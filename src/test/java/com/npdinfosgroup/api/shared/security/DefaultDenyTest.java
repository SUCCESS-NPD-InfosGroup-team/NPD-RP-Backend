package com.npdinfosgroup.api.shared.security;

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
 * Default deny of {@link SecurityConfig}: a valid token whose role is not one of {@link Role} reaches
 * no route, not even the reads every known role has.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class DefaultDenyTest {

	private static final String PLANNER_READ = "/api/v1/planner/catalogs/statuses";

	@Autowired
	private RestTestClient client;

	/** A token with an unknown role gets 403 and no data. */
	@Test
	void forbidsATokenWithoutAKnownRole() {
		get("unknown-role").expectStatus()
			.isForbidden()
			.expectBody()
			.jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** A known role, even the most limited one, still reads the planner. */
	@Test
	void letsAKnownRoleRead() {
		get(Role.GUEST.realmName()).expectStatus().isOk();
	}

	private RestTestClient.ResponseSpec get(String token) {
		return client.get().uri(PLANNER_READ).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

}
