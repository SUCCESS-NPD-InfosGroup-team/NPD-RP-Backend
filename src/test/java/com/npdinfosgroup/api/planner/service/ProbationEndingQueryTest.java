package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.response.ProbationEndingResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link ResourceSearchService#probationEndingBetween} against the real {@code resource_v} view
 * (SCRUM-243, design Decision 1): only people on probation and not on Baja whose day 90 is inside the
 * range, both days included, soonest first and then by name.
 * <p>
 * The range is far in the future, so the people of other tests never fall inside it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProbationEndingQueryTest {

	private static final LocalDate FROM = LocalDate.of(2040, 3, 1);

	private static final LocalDate TO = FROM.plusDays(15);

	@Autowired
	private ResourceSearchService service;

	@Autowired
	private JdbcClient jdbc;

	private long portalId;

	private long lorenaId;

	/**
	 * "CP Portal" of "CP BANESCO", led by Lorena. In the range: Ana (Activo, on the first day), Beto
	 * (Licencia, last day, no project and no lead) and Carla (Activo, last day). Out: Dario (Baja), Elena
	 * (not on probation), Fabio (the day before) and Gloria (the day after).
	 */
	@BeforeEach
	void createPeople() {
		long client = jdbc.sql("INSERT INTO client (name) VALUES ('CP BANESCO') RETURNING id").query(Long.class).single();
		portalId = jdbc.sql("INSERT INTO project (client_id, name, active) VALUES (:client, 'CP Portal', true) RETURNING id")
			.param("client", client)
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO job_position (name) VALUES ('CP Posicion')").update();
		lorenaId = insertEmployee("CP-0", "CP Lorena", "ACTIVO", null, null, FROM.minusYears(3), false);
		insertEmployee("CP-1", "CP Ana", "ACTIVO", portalId, lorenaId, FROM, true);
		insertEmployee("CP-2", "CP Beto", "LICENCIA", null, null, TO, true);
		insertEmployee("CP-3", "CP Carla", "ACTIVO", portalId, lorenaId, TO, true);
		insertEmployee("CP-4", "CP Dario", "BAJA", portalId, lorenaId, FROM.plusDays(5), true);
		insertEmployee("CP-5", "CP Elena", "ACTIVO", portalId, lorenaId, FROM.plusDays(5), false);
		insertEmployee("CP-6", "CP Fabio", "ACTIVO", portalId, lorenaId, FROM.minusDays(1), true);
		insertEmployee("CP-7", "CP Gloria", "ACTIVO", portalId, lorenaId, TO.plusDays(1), true);
	}

	/** Deletes the rows of the test, so the database is as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'CP-%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'CP-%'").update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'CP %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'CP %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'CP %'").update();
	}

	/**
	 * Both ends included; Baja, unchecked, earlier and later left out; Licencia included; soonest day 90
	 * first, then by name.
	 */
	@Test
	void givesThePeopleOnProbationEndingInsideTheRange() {
		assertThat(service.probationEndingBetween(FROM, TO))
			.extracting(ProbationEndingResource::fullName, ProbationEndingResource::probationEndDate)
			.containsExactly(tuple("CP Ana", FROM), tuple("CP Beto", TO), tuple("CP Carla", TO));
	}

	/** Each person carries the employee number, client, project and NPD lead; without them, nulls. */
	@Test
	void carriesTheProjectAndTheLead() {
		assertThat(service.probationEndingBetween(FROM, TO))
			.extracting(ProbationEndingResource::employeeCode, ProbationEndingResource::clientName,
					ProbationEndingResource::projectName, ProbationEndingResource::leaderName)
			.containsExactly(tuple("CP-1", "CP BANESCO", "CP Portal", "CP Lorena"), tuple("CP-2", null, null, null),
					tuple("CP-3", "CP BANESCO", "CP Portal", "CP Lorena"));
	}

	/** A range with nobody inside gives an empty list, not an error. */
	@Test
	void givesNothingWhenNobodyEndsInTheRange() {
		assertThat(service.probationEndingBetween(FROM.plusDays(1), FROM.plusDays(4))).isEmpty();
	}

	private long insertEmployee(String code, String name, String status, Long project, Long leader,
			LocalDate probationEnd, boolean onProbation) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, project_id,
				                      leader_id, on_probation)
				VALUES (:code, :name,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'CP Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = :status),
				        :project, :leader, :onProbation)
				RETURNING id""")
			.param("code", code)
			.param("name", name)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.param("leader", leader, Types.BIGINT)
			.param("hireDate", probationEnd.minusDays(90), Types.DATE)
			.param("onProbation", onProbation)
			.query(Long.class)
			.single();
	}

}
