package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.UUID;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.dto.response.NoticeExclusionResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeUserResponse;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Reading the notice settings against a real PostgreSQL (SCRUM-59 design, Decision 4): one notice with its
 * fixed recipients, the ACTIVE users to search among and its exclusion list.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeSettingsQueryServiceTest {

	private static final String DOMAIN = "@notice-query-test.example";

	@Autowired
	private NoticeSettingsQueryService queries;

	@Autowired
	private JdbcClient jdbc;

	/** One ACTIVE Customer Success user, excluded from the contract end notice, and a PENDING one. */
	@BeforeEach
	void createUsers() {
		long kathya = user("kathya" + DOMAIN, "ACTIVE");
		user("pending" + DOMAIN, "PENDING");
		jdbc.sql("""
				INSERT INTO notice_exclusion (notice_setting_id, app_user_id, excluded_by, excluded_at)
				SELECT id, :user, 'ops.user', now() FROM notice_setting WHERE type = 'CLIENT_CONTRACT_END'""")
			.param("user", kathya)
			.update();
	}

	/** Deletes the users of the test, and their exclusions with them. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM app_user WHERE email LIKE :pattern").param("pattern", "%" + DOMAIN).update();
	}

	/** The fixed sender and roles, the ACTIVE users to search among and the exclusions (spec CA-03, CA-05). */
	@Test
	void readsANotice() {
		NoticeSettingResponse contract = queries.detail("client-contract-end");

		assertThat(contract.sendDays()).containsExactly(30, 15);
		assertThat(contract.from()).isNotBlank();
		assertThat(contract.resendEveryDays()).isNull();
		assertThat(contract.to().role()).isEqualTo("customer-success");
		assertThat(contract.to().count()).isPositive();
		assertThat(contract.cc().role()).isEqualTo("operations-administrator");
		assertThat(contract.recipients()).extracting(NoticeUserResponse::email)
			.contains("kathya" + DOMAIN)
			.doesNotContain("pending" + DOMAIN);
		assertThat(contract.exclusions()).extracting(NoticeExclusionResponse::email, NoticeExclusionResponse::excludedBy)
			.containsExactly(tuple("kathya" + DOMAIN, "ops.user"));

		NoticeSettingResponse probation = queries.detail("probation-end");
		assertThat(probation.cc()).isNull();
		assertThat(probation.resendEveryDays()).isEqualTo(7);
		assertThat(probation.exclusions()).isEmpty();
	}

	/** Another notice name is not found (404). */
	@Test
	void refusesAnUnknownNotice() {
		assertThatThrownBy(() -> queries.detail("vacation-summary")).isInstanceOf(NotFoundException.class);
	}

	private long user(String email, String state) {
		return jdbc.sql("""
				INSERT INTO app_user (keycloak_id, full_name, email, role, state, created_at, created_by)
				VALUES (:keycloakId, :email, :email, 'customer-success', :state, now(), 'test') RETURNING id""")
			.param("keycloakId", UUID.randomUUID())
			.param("email", email)
			.param("state", state)
			.query(Long.class)
			.single();
	}

}
