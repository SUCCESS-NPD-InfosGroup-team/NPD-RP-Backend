package com.npdinfosgroup.api.notifications.service;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Platform users for the notice integration tests (SCRUM-313): the notices go to the ACTIVE users of each
 * role. Every address ends in {@value #DOMAIN}, so {@link #deleteAll} removes only these users; other tests
 * may leave users of their own, so the tests check that these addresses are in, not the whole list.
 */
final class NoticeTestUsers {

	static final String DOMAIN = "@notice-test.example";

	static final String CUSTOMER_SUCCESS = "cs" + DOMAIN;

	static final String OPERATIONS = "ops" + DOMAIN;

	/** A Customer Success user who never entered the platform: never a recipient. */
	static final String PENDING_CUSTOMER_SUCCESS = "cs.pending" + DOMAIN;

	private NoticeTestUsers() {
	}

	/** One ACTIVE Customer Success user, one ACTIVE Operations administrator and one PENDING Customer Success. */
	static void createAll(JdbcClient jdbc) {
		create(jdbc, CUSTOMER_SUCCESS, "customer-success", "ACTIVE");
		create(jdbc, OPERATIONS, "operations-administrator", "ACTIVE");
		create(jdbc, PENDING_CUSTOMER_SUCCESS, "customer-success", "PENDING");
	}

	static void deleteAll(JdbcClient jdbc) {
		jdbc.sql("DELETE FROM app_user WHERE email LIKE :pattern").param("pattern", "%" + DOMAIN).update();
	}

	private static void create(JdbcClient jdbc, String email, String role, String state) {
		jdbc.sql("""
				INSERT INTO app_user (keycloak_id, full_name, email, role, state, created_at, created_by)
				VALUES (:keycloakId, :email, :email, :role, :state, now(), 'test')""")
			.param("keycloakId", UUID.randomUUID())
			.param("email", email)
			.param("role", role)
			.param("state", state)
			.update();
	}

}
