package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The Talent Review result an evaluation copies to the resource (SCRUM-249 CA-04), against a real
 * PostgreSQL: saved with a new version, audited with the names and the actor, and nothing written when the
 * value does not change.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TalentReviewSyncIntegrationTest {

	private static final String ACTOR = "operations-administrator.user";

	@Autowired
	private ResourceUpdateService service;

	@Autowired
	private JdbcClient jdbc;

	private long employeeId;

	private short promising;

	private short leader;

	/** An active collaborator hired in 2024 whose Talent Review result is "Futuro prometedor". */
	@BeforeEach
	void createCollaborator() {
		promising = talentReview("FUTURO_PROMETEDOR");
		leader = talentReview("FUTURO_LIDER");
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('TR Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id,
				                      talent_review_id)
				VALUES ('TR-1', 'TR Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2024-11-04', (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :talentReview)
				RETURNING id""")
			.param("position", positionId)
			.param("talentReview", promising)
			.query(Long.class)
			.single();
	}

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", employeeId)
			.update();
		jdbc.sql("DELETE FROM employee WHERE code = 'TR-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'TR Analista'").update();
	}

	/** The new value is saved with a new version, and one audit row has both names and the actor. */
	@Test
	void savesAndAuditsTheNewValue() {
		long versionBefore = version();

		service.updateTalentReview(employeeId, leader, ACTOR);

		assertThat(jdbc.sql("SELECT talent_review_id FROM employee WHERE id = :id")
			.param("id", employeeId)
			.query(Short.class)
			.single()).isEqualTo(leader);
		assertThat(version()).isGreaterThan(versionBefore);
		assertThat(auditRows()).containsExactly(
				Map.of("field", "talentReview", "old_value", "Futuro prometedor", "new_value", "Futuro líder",
						"actor", ACTOR, "action", "UPDATE"));
		assertThat(roleChanges()).isZero();
	}

	/** The same value saves nothing: same version, no audit row. */
	@Test
	void writesNothingForTheSameValue() {
		long versionBefore = version();

		service.updateTalentReview(employeeId, promising, ACTOR);

		assertThat(version()).isEqualTo(versionBefore);
		assertThat(auditRows()).isEmpty();
	}

	/** A resource that does not exist is a 404. */
	@Test
	void rejectsAnUnknownResource() {
		assertThatExceptionOfType(NotFoundException.class)
			.isThrownBy(() -> service.updateTalentReview(-1L, leader, ACTOR));
	}

	private short talentReview(String code) {
		return jdbc.sql("SELECT id FROM talent_review WHERE code = :code")
			.param("code", code)
			.query(Short.class)
			.single();
	}

	private long version() {
		return jdbc.sql("SELECT version FROM employee WHERE id = :id").param("id", employeeId).query(Long.class).single();
	}

	private List<Map<String, Object>> auditRows() {
		return jdbc.sql("""
				SELECT field, old_value, new_value, actor, action FROM audit_log
				WHERE entity_type = 'employee' AND entity_id = :id""")
			.param("id", employeeId)
			.query()
			.listOfRows();
	}

	private long roleChanges() {
		return jdbc.sql("SELECT count(*) FROM history_entry WHERE employee_id = :id AND type = 'ROLE_CHANGE'")
			.param("id", employeeId)
			.query(Long.class)
			.single();
	}

}
