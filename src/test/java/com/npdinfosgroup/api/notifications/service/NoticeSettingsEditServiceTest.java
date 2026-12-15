package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.dto.request.UpdateNoticeSettingCommand;
import com.npdinfosgroup.api.notifications.dto.request.UpdateNoticeSettingRequest;
import com.npdinfosgroup.api.notifications.dto.response.NoticeExclusionResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingResponse;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Saving a notice against a real PostgreSQL (SCRUM-59 design, Decisions 2, 4 and 5): the days and the
 * exclusion list are replaced and audited, and an invalid form saves nothing.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeSettingsEditServiceTest {

	private static final String DOMAIN = "@notice-edit-test.example";

	@Autowired
	private NoticeSettingsEditService editService;

	@Autowired
	private NoticeSettingsService settings;

	@Autowired
	private JdbcClient jdbc;

	private long kathya;

	private long gisela;

	/** Two ACTIVE Customer Success users. */
	@BeforeEach
	void createUsers() {
		kathya = user("kathya" + DOMAIN, "customer-success");
		gisela = user("gisela" + DOMAIN, "customer-success");
	}

	/** Puts the seeded days back and deletes the users, their exclusions and the audit rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("UPDATE notice_setting SET send_days = '{30,15,7}' WHERE type = 'ASSIGNMENT_END'").update();
		jdbc.sql("UPDATE notice_setting SET send_days = '{15}' WHERE type = 'PROBATION_END'").update();
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'notice_setting'").update();
		jdbc.sql("DELETE FROM app_user WHERE email LIKE :pattern").param("pattern", "%" + DOMAIN).update();
	}

	/** New days and exclusions are used by the next run and audited with who, the old and the new value. */
	@Test
	void savesAndAuditsTheDaysAndTheExclusions() {
		NoticeSettingResponse saved = save("assignment-end", List.of(20, 10, 5), List.of(kathya, gisela));

		assertThat(saved.sendDays()).containsExactly(20, 10, 5);
		assertThat(saved.exclusions()).extracting(NoticeExclusionResponse::userId).containsExactlyInAnyOrder(kathya,
				gisela);
		assertThat(saved.lastChange().by()).isEqualTo("ops.user");
		assertThat(settings.sendDays(NoticeType.ASSIGNMENT_END)).containsExactly(20, 10, 5);
		assertThat(settings.excludedUserIds(NoticeType.ASSIGNMENT_END)).containsExactlyInAnyOrder(kathya, gisela);
		assertThat(settings.excludedUserIds(NoticeType.CLIENT_CONTRACT_END)).doesNotContain(kathya, gisela);
		assertThat(auditRows()).containsExactlyInAnyOrder(tuple("sendDays", "30, 15, 7", "20, 10, 5"),
				tuple("excluded", null, "gisela" + DOMAIN + ", kathya" + DOMAIN));
	}

	/** A person removed from the list gets the notice again (spec CA-04); unchanged days leave no audit row. */
	@Test
	void removesAnExclusion() {
		save("assignment-end", List.of(30, 15, 7), List.of(kathya, gisela));
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'notice_setting'").update();

		save("assignment-end", List.of(30, 15, 7), List.of(gisela));

		assertThat(settings.excludedUserIds(NoticeType.ASSIGNMENT_END)).containsExactly(gisela);
		assertThat(auditRows()).containsExactly(
				tuple("excluded", "gisela" + DOMAIN + ", kathya" + DOMAIN, "gisela" + DOMAIN));
	}

	/** Spec CA-07: every wrong value is answered at once, and nothing is saved. */
	@Test
	void refusesInvalidValues() {
		long leader = user("leader" + DOMAIN, "npd-leader");

		assertThatThrownBy(() -> save("assignment-end", Arrays.asList(30, 0, 31), List.of(leader)))
			.isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getProblems())
				.extracting(FieldProblem::field, FieldProblem::code)
				.containsExactly(tuple("sendDays[1]", FieldErrorCode.OUT_OF_RANGE),
						tuple("sendDays[2]", FieldErrorCode.NOT_DESCENDING),
						tuple("excludedUserIds", FieldErrorCode.UNKNOWN_ID)));
		assertThatThrownBy(() -> save("probation-end", List.of(90), List.of()))
			.isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getProblems())
				.extracting(FieldProblem::field)
				.containsExactly("sendDays[0]"));
		assertThatThrownBy(() -> save("client-contract-end", List.of(30), null))
			.isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getProblems())
				.extracting(FieldProblem::field, FieldProblem::code)
				.containsExactly(tuple("sendDays", FieldErrorCode.INVALID_FORMAT)));

		assertThat(settings.sendDays(NoticeType.ASSIGNMENT_END)).containsExactly(30, 15, 7);
		assertThat(settings.excludedUserIds(NoticeType.ASSIGNMENT_END)).isEmpty();
		assertThat(auditRows()).isEmpty();
	}

	private NoticeSettingResponse save(String type, List<Integer> days, List<Long> excluded) {
		return editService.update(new UpdateNoticeSettingCommand(type, new UpdateNoticeSettingRequest(days, excluded),
				"ops.user"));
	}

	private List<Tuple> auditRows() {
		return jdbc.sql("SELECT field, old_value, new_value FROM audit_log WHERE entity_type = 'notice_setting'")
			.query((row, n) -> tuple(row.getString(1), row.getString(2), row.getString(3)))
			.list();
	}

	private long user(String email, String role) {
		return jdbc.sql("""
				INSERT INTO app_user (keycloak_id, full_name, email, role, state, created_at, created_by)
				VALUES (:keycloakId, :email, :email, :role, 'ACTIVE', now(), 'test') RETURNING id""")
			.param("keycloakId", UUID.randomUUID())
			.param("email", email)
			.param("role", role)
			.query(Long.class)
			.single();
	}

}
