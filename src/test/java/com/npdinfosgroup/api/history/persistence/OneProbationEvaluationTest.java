package com.npdinfosgroup.api.history.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * V20 (SCRUM-249 design decision 3): at most one probation evaluation per collaborator, and the query that
 * tells whether a collaborator already has one, against a real PostgreSQL.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OneProbationEvaluationTest {

	@Autowired
	private HistoryEntryRepository repository;

	@Autowired
	private JdbcClient jdbc;

	private long anaId;

	private long betoId;

	/** Two active collaborators without history. */
	@BeforeEach
	void createCollaborators() {
		jdbc.sql("INSERT INTO job_position (name) VALUES ('OP Posicion')").update();
		anaId = insertEmployee("OP-1");
		betoId = insertEmployee("OP-2");
	}

	/** Deletes the rows of the test; the history goes with the employees. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'OP-%'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'OP Posicion'").update();
	}

	/** A second probation evaluation of the same person is refused by the unique index. */
	@Test
	void refusesASecondProbationEvaluation() {
		insertEvaluation(anaId, "PROBATION");

		assertThatExceptionOfType(DuplicateKeyException.class).isThrownBy(() -> insertEvaluation(anaId, "PROBATION"))
			.withMessageContaining("history_entry_one_probation");
	}

	/** Additional evaluations have no limit, and each person has their own probation evaluation. */
	@Test
	void acceptsAdditionalEvaluationsAndOtherPeople() {
		insertEvaluation(anaId, "PROBATION");
		insertEvaluation(anaId, "ADDITIONAL");
		insertEvaluation(anaId, "ADDITIONAL");
		insertEvaluation(betoId, "PROBATION");

		assertThat(jdbc.sql("SELECT count(*) FROM history_entry WHERE employee_id IN (:ana, :beto)")
			.param("ana", anaId)
			.param("beto", betoId)
			.query(Long.class)
			.single()).isEqualTo(4);
	}

	/** Only a probation evaluation of that person counts as having one. */
	@Test
	void tellsWhetherSomeoneHasAProbationEvaluation() {
		insertEvaluation(anaId, "PROBATION");
		insertEvaluation(betoId, "ADDITIONAL");

		assertThat(has(anaId, EvaluationKind.PROBATION)).isTrue();
		assertThat(has(betoId, EvaluationKind.PROBATION)).isFalse();
		assertThat(has(betoId, EvaluationKind.ADDITIONAL)).isTrue();
	}

	private boolean has(long employeeId, EvaluationKind kind) {
		return repository.existsByEmployeeIdAndTypeAndEvaluationKind(employeeId, HistoryEntryType.EVALUATION, kind);
	}

	private long insertEmployee(String code) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'OP Posicion'), DATE '2026-10-01',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""")
			.param("code", code)
			.query(Long.class)
			.single();
	}

	private void insertEvaluation(long employeeId, String kind) {
		jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, evaluation_kind, talent_review_id, rating,
				                           created_by)
				VALUES (:id, 'EVALUATION', current_date, :kind, 1, 4, 'test')""")
			.param("id", employeeId)
			.param("kind", kind)
			.update();
	}

}
