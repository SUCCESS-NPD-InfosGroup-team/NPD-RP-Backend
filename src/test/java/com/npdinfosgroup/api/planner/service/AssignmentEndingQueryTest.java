package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.response.AssignmentEndingResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link ResourceSearchService#assignmentsEndingBetween} against the real {@code resource_v} view
 * (SCRUM-244, design Decision 1): only assignments in an active project, of people not on Baja, whose end
 * date is inside the range, both days included; by end date, then client, project and name.
 * <p>
 * The range is far in the future, so the people of other tests never fall inside it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AssignmentEndingQueryTest {

	private static final LocalDate FROM = LocalDate.of(2040, 3, 1);

	private static final LocalDate TO = FROM.plusDays(30);

	@Autowired
	private ResourceSearchService service;

	@Autowired
	private JdbcClient jdbc;

	private long tigoId;

	private long portalId;

	private long appId;

	private long soporteId;

	private long lorenaId;

	/**
	 * Banesco: "CA Portal" and "CA App", led by Lorena; "CA Cerrado" inactive. Tigo: "CA Soporte". In the
	 * range: Ana (Portal, first day), Beto (App, last day, Licencia), Carla (Portal, last day) and Elena
	 * (Soporte, last day, no lead). Out: Dario (Baja), Fabio (indefinite), Gloria (no project), Hugo
	 * (inactive project), Ines (the day before) and Juan (the day after).
	 */
	@BeforeEach
	void createAssignments() {
		long banescoId = insertClient("CA BANESCO");
		tigoId = insertClient("CA TIGO");
		portalId = insertProject(banescoId, "CA Portal", true);
		appId = insertProject(banescoId, "CA App", true);
		long cerradoId = insertProject(banescoId, "CA Cerrado", false);
		soporteId = insertProject(tigoId, "CA Soporte", true);
		jdbc.sql("INSERT INTO job_position (name) VALUES ('CA Posicion')").update();
		lorenaId = insertEmployee("CA-0", "CA Lorena", "ACTIVO", null, null, null);
		insertEmployee("CA-1", "CA Ana", "ACTIVO", portalId, lorenaId, FROM);
		insertEmployee("CA-2", "CA Beto", "LICENCIA", appId, lorenaId, TO);
		insertEmployee("CA-3", "CA Carla", "ACTIVO", portalId, lorenaId, TO);
		insertEmployee("CA-4", "CA Dario", "BAJA", portalId, lorenaId, FROM.plusDays(5));
		insertEmployee("CA-5", "CA Elena", "ACTIVO", soporteId, null, TO);
		insertEmployee("CA-6", "CA Fabio", "ACTIVO", portalId, lorenaId, null);
		insertEmployee("CA-7", "CA Gloria", "ACTIVO", null, lorenaId, FROM.plusDays(5));
		insertEmployee("CA-8", "CA Hugo", "ACTIVO", cerradoId, lorenaId, FROM.plusDays(5));
		insertEmployee("CA-9", "CA Ines", "ACTIVO", portalId, lorenaId, FROM.minusDays(1));
		insertEmployee("CA-10", "CA Juan", "ACTIVO", portalId, lorenaId, TO.plusDays(1));
	}

	/** Deletes the rows of the test, so the database is as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'CA-%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'CA-%'").update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'CA %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'CA %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'CA %'").update();
	}

	/**
	 * Both ends included; Baja, indefinite, no project, inactive project, earlier and later left out;
	 * Licencia included; by end date, then client, project and name.
	 */
	@Test
	void givesTheAssignmentsEndingInsideTheRange() {
		assertThat(service.assignmentsEndingBetween(FROM, TO))
			.extracting(AssignmentEndingResource::fullName, AssignmentEndingResource::clientName,
					AssignmentEndingResource::projectName, AssignmentEndingResource::endDate)
			.containsExactly(tuple("CA Ana", "CA BANESCO", "CA Portal", FROM),
					tuple("CA Beto", "CA BANESCO", "CA App", TO), tuple("CA Carla", "CA BANESCO", "CA Portal", TO),
					tuple("CA Elena", "CA TIGO", "CA Soporte", TO));
	}

	/** Each assignment carries the ids to group by client and the lead, null without one. */
	@Test
	void carriesTheIdsAndTheLead() {
		assertThat(service.assignmentsEndingBetween(TO, TO))
			.extracting(AssignmentEndingResource::employeeCode, AssignmentEndingResource::projectId,
					AssignmentEndingResource::leaderName)
			.containsExactly(tuple("CA-2", appId, "CA Lorena"), tuple("CA-3", portalId, "CA Lorena"),
					tuple("CA-5", soporteId, null));
		assertThat(service.assignmentsEndingBetween(TO, TO)).last()
			.extracting(AssignmentEndingResource::clientId)
			.isEqualTo(tigoId);
	}

	/** A range with nothing inside gives an empty list, not an error. */
	@Test
	void givesNothingWhenNoAssignmentEndsInTheRange() {
		assertThat(service.assignmentsEndingBetween(FROM.plusDays(6), FROM.plusDays(20))).isEmpty();
	}

	private long insertClient(String name) {
		return jdbc.sql("INSERT INTO client (name) VALUES (:name) RETURNING id")
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private long insertProject(long clientId, String name, boolean active) {
		return jdbc.sql("INSERT INTO project (client_id, name, active) VALUES (:client, :name, :active) RETURNING id")
			.param("client", clientId)
			.param("name", name)
			.param("active", active)
			.query(Long.class)
			.single();
	}

	private long insertEmployee(String code, String name, String status, Long project, Long leader,
			LocalDate projectEnd) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, project_id,
				                      leader_id, project_end_date)
				VALUES (:code, :name,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'CA Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = :status),
				        :project, :leader, :projectEnd)
				RETURNING id""")
			.param("code", code)
			.param("name", name)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.param("leader", leader, Types.BIGINT)
			.param("projectEnd", projectEnd, Types.DATE)
			.param("hireDate", FROM.minusYears(2), Types.DATE)
			.query(Long.class)
			.single();
	}

}
