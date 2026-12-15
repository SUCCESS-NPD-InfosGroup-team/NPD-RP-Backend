package com.npdinfosgroup.api.notifications.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
 * The notice settings through the API (SCRUM-59 design, Decision 4): the three notices, the detail of
 * one with its fixed recipients and its exclusion list, saving one, and who can use them (spec CA-08).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeSettingControllerTest {

	private static final String SETTINGS = "/api/v1/notifications/settings";

	private static final String ADMIN = "operations-administrator";

	private static final String DOMAIN = "@notice-setting-test.example";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	/** One ACTIVE Customer Success user, excluded from the contract end notice, and a PENDING one. */
	@BeforeEach
	void createUsers() {
		long kathya = user("kathya" + DOMAIN, "customer-success", "ACTIVE");
		user("pending" + DOMAIN, "customer-success", "PENDING");
		jdbc.sql("""
				INSERT INTO notice_exclusion (notice_setting_id, app_user_id, excluded_by, excluded_at)
				SELECT id, :user, 'operations-administrator.user', now() FROM notice_setting
				WHERE type = 'CLIENT_CONTRACT_END'""")
			.param("user", kathya)
			.update();
	}

	/** Deletes the users of the test, and their exclusions with them. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM app_user WHERE email LIKE :pattern").param("pattern", "%" + DOMAIN).update();
	}

	/** The three notices, in the order of the page, with their days and how many people they exclude. */
	@Test
	void listsTheThreeNotices() {
		get(SETTINGS).expectStatus().isOk()
			.expectBody()
			.jsonPath("$.items[*].type").isEqualTo(List.of("client-contract-end", "probation-end", "assignment-end"))
			.jsonPath("$.items[0].sendDays").isEqualTo(List.of(30, 15))
			.jsonPath("$.items[0].excludedCount").isEqualTo(1)
			.jsonPath("$.items[1].sendDays").isEqualTo(List.of(15))
			.jsonPath("$.items[2].sendDays").isEqualTo(List.of(30, 15, 7))
			.jsonPath("$.items[2].excludedCount").isEqualTo(0);
	}

	/** The fixed sender and roles, the ACTIVE users to search among and the exclusion list (spec CA-03, CA-05). */
	@Test
	void readsANotice() {
		get(SETTINGS + "/client-contract-end").expectStatus().isOk()
			.expectBody()
			.jsonPath("$.type").isEqualTo("client-contract-end")
			.jsonPath("$.from").isNotEmpty()
			.jsonPath("$.resendEveryDays").isEmpty()
			.jsonPath("$.to.role").isEqualTo("customer-success")
			.jsonPath("$.cc.role").isEqualTo("operations-administrator")
			.jsonPath("$.recipients[?(@.email == 'kathya" + DOMAIN + "')].role").isEqualTo(List.of("customer-success"))
			.jsonPath("$.recipients[?(@.email == 'pending" + DOMAIN + "')]").isEmpty()
			.jsonPath("$.exclusions[?(@.email == 'kathya" + DOMAIN + "')].excludedBy")
			.isEqualTo(List.of("operations-administrator.user"));
		get(SETTINGS + "/probation-end").expectStatus().isOk()
			.expectBody()
			.jsonPath("$.to.role").isEqualTo("operations-administrator")
			.jsonPath("$.cc").isEmpty()
			.jsonPath("$.resendEveryDays").isEqualTo(7)
			.jsonPath("$.exclusions").isEmpty();
	}

	/** Saving answers the notice as saved; an invalid form answers every field error (spec CA-07). */
	@Test
	void savesANotice() {
		try {
			client.put().uri(SETTINGS + "/probation-end").header(AUTHORIZATION, "Bearer " + ADMIN)
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("sendDays", List.of(10), "excludedUserIds", List.of()))
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.sendDays").isEqualTo(List.of(10))
				.jsonPath("$.lastChange.by").isEqualTo("operations-administrator.user");
			client.put().uri(SETTINGS + "/client-contract-end").header(AUTHORIZATION, "Bearer " + ADMIN)
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("sendDays", List.of(15, 30)))
				.exchange()
				.expectStatus().isBadRequest()
				.expectBody()
				.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
				.jsonPath("$.errors[0].field").isEqualTo("sendDays[1]")
				.jsonPath("$.errors[0].message").isEqualTo("Debe ser menor que el aviso anterior.");
		}
		finally {
			jdbc.sql("UPDATE notice_setting SET send_days = '{15}' WHERE type = 'PROBATION_END'").update();
			jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'notice_setting'").update();
		}
	}

	/**
	 * Spec CA-06: the preview has the e-mail of a real case and the users of the roles, the excluded ones
	 * marked. A project ending today is the soonest case there can be.
	 */
	@Test
	void previewsANotice() {
		long client = jdbc.sql("INSERT INTO client (name) VALUES ('PV BANESCO') RETURNING id").query(Long.class).single();
		jdbc.sql("INSERT INTO project (client_id, name, contract_end_date, active) VALUES (:client, 'PV Portal', "
				+ ":end, true)")
			.param("client", client)
			.param("end", LocalDate.now(ZoneId.of("America/Bogota")))
			.update();
		try {
			get(SETTINGS + "/client-contract-end/preview").expectStatus().isOk()
				.expectBody()
				.jsonPath("$.available").isEqualTo(true)
				.jsonPath("$.subject").isNotEmpty()
				.jsonPath("$.html").value(String.class, html -> assertThat(html).contains("<html"))
				.jsonPath("$.to[?(@.email == 'kathya" + DOMAIN + "')].excluded").isEqualTo(List.of(true))
				.jsonPath("$.cc").isArray();
		}
		finally {
			jdbc.sql("DELETE FROM project WHERE client_id = :client").param("client", client).update();
			jdbc.sql("DELETE FROM client WHERE id = :client").param("client", client).update();
		}
		get(SETTINGS + "/nothing/preview").expectStatus().isNotFound();
	}

	/** Another notice name is 404. */
	@Test
	void refusesAnUnknownNotice() {
		get(SETTINGS + "/vacation-summary").expectStatus().isNotFound()
			.expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
	}

	/** Spec CA-08: every other role gets 403. */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		client.get().uri(SETTINGS + "/assignment-end").header(AUTHORIZATION, "Bearer " + role).exchange()
			.expectStatus().isForbidden();
		client.get().uri(SETTINGS).header(AUTHORIZATION, "Bearer " + role).exchange().expectStatus().isForbidden();
		client.put().uri(SETTINGS + "/assignment-end").header(AUTHORIZATION, "Bearer " + role)
			.contentType(MediaType.APPLICATION_JSON)
			.body(Map.of("sendDays", List.of(30, 15, 7)))
			.exchange()
			.expectStatus().isForbidden();
	}

	private RestTestClient.ResponseSpec get(String uri) {
		return client.get().uri(uri).header(AUTHORIZATION, "Bearer " + ADMIN).exchange();
	}

	private long user(String email, String role, String state) {
		return jdbc.sql("""
				INSERT INTO app_user (keycloak_id, full_name, email, role, state, created_at, created_by)
				VALUES (:keycloakId, :email, :email, :role, :state, now(), 'test') RETURNING id""")
			.param("keycloakId", UUID.randomUUID())
			.param("email", email)
			.param("role", role)
			.param("state", state)
			.query(Long.class)
			.single();
	}

}
