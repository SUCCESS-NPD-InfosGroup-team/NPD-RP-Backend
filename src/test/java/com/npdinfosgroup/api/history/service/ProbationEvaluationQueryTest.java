package com.npdinfosgroup.api.history.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link TimelineQueryService#withProbationEvaluation} against the real {@code history_entry} table
 * (SCRUM-243, design Decision 2): only an evaluation of kind «periodo de prueba» counts.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProbationEvaluationQueryTest {

	@Autowired
	private TimelineQueryService service;

	@Autowired
	private JdbcClient jdbc;

	private long anaId;

	private long betoId;

	private long carlaId;

	private long darioId;

	/**
	 * Ana has a probation and an additional evaluation (only one probation
	 * evaluation fits, V20), Beto only an additional one, Carla only a recognition and Dario
	 * nothing.
	 */
	@BeforeEach
	void createHistory() {
		jdbc.sql("INSERT INTO job_position (name) VALUES ('PE Posicion')").update();
		anaId = insertEmployee("PE-1");
		betoId = insertEmployee("PE-2");
		carlaId = insertEmployee("PE-3");
		darioId = insertEmployee("PE-4");
		insertEvaluation(anaId, "PROBATION");
		insertEvaluation(anaId, "ADDITIONAL");
		insertEvaluation(betoId, "ADDITIONAL");
		jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, title, description, created_by)
				VALUES (:id, 'RECOGNITION', current_date, 'Reconocimiento', 'Buen trabajo', 'test')""")
			.param("id", carlaId)
			.update();
	}

	/** Deletes the rows of the test; the history goes with the employees. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'PE-%'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'PE %'").update();
	}

	/** Only who has a probation evaluation, once even with other evaluations; additional ones and other entries do not count. */
	@Test
	void givesOnlyThePeopleWithAProbationEvaluation() {
		assertThat(service.withProbationEvaluation(List.of(anaId, betoId, carlaId, darioId))).containsExactly(anaId);
	}

	/** Someone not asked for is never returned. */
	@Test
	void looksOnlyAtThePeopleAskedFor() {
		assertThat(service.withProbationEvaluation(List.of(betoId, darioId))).isEmpty();
	}

	/** No one asked for gives an empty set. */
	@Test
	void givesNothingForNoPeople() {
		assertThat(service.withProbationEvaluation(List.of())).isEmpty();
	}

	private long insertEmployee(String code) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES (:code, :code,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'PE Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""")
			.param("code", code)
			.param("hireDate", LocalDate.of(2026, 1, 15))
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
