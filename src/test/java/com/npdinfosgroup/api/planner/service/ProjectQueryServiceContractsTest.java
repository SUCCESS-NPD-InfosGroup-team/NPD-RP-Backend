package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.response.ContractEndingProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link ProjectQueryService#contractsEndingBetween} against the real {@code project_summary_v} view
 * (SCRUM-194, design Decision 1): only active projects whose client contract ends inside the range,
 * both days included, soonest first, with the team counted without Baja.
 * <p>
 * The range is far in the future, so the projects of other tests never fall inside it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProjectQueryServiceContractsTest {

	private static final LocalDate FROM = LocalDate.of(2040, 3, 1);

	private static final LocalDate TO = FROM.plusDays(30);

	@Autowired
	private ProjectQueryService service;

	@Autowired
	private JdbcClient jdbc;

	private long portalId;

	private long appId;

	private long soporteId;

	/**
	 * Banesco: "CE Portal" ends on the first day (two active collaborators and one on Baja), "CE App"
	 * on the last day, "CE Cerrado" inside the range but inactive, "CE Antes" the day before and
	 * "CE Despues" the day after. Tigo: "CE Soporte" on the last day too, "CE Sin fecha" without end.
	 */
	@BeforeEach
	void createProjects() {
		long banesco = insertClient("CE BANESCO");
		long tigo = insertClient("CE TIGO");
		portalId = insertProject(banesco, "CE Portal", FROM, true);
		appId = insertProject(banesco, "CE App", TO, true);
		insertProject(banesco, "CE Cerrado", FROM.plusDays(10), false);
		insertProject(banesco, "CE Antes", FROM.minusDays(1), true);
		insertProject(banesco, "CE Despues", TO.plusDays(1), true);
		soporteId = insertProject(tigo, "CE Soporte", TO, true);
		insertProject(tigo, "CE Sin fecha", null, true);
		jdbc.sql("INSERT INTO job_position (name) VALUES ('CE Posicion')").update();
		insertEmployee("CE-1", "ACTIVO", portalId);
		insertEmployee("CE-2", "LICENCIA", portalId);
		insertEmployee("CE-3", "BAJA", portalId);
	}

	/** Deletes the rows of the test, so the database is as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'CE-%'").update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'CE %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'CE %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'CE %'").update();
	}

	/** Both ends of the range are included; inactive, earlier and later projects are left out. */
	@Test
	void givesTheActiveProjectsEndingInsideTheRange() {
		assertThat(service.contractsEndingBetween(FROM, TO))
			.extracting(ContractEndingProject::id)
			.containsExactly(portalId, appId, soporteId);
	}

	/** Soonest end first; the same end date goes by client name, then by project name. */
	@Test
	void ordersBySoonestEndThenClientAndProject() {
		assertThat(service.contractsEndingBetween(FROM, TO))
			.extracting(ContractEndingProject::clientName, ContractEndingProject::projectName,
					ContractEndingProject::contractEndDate)
			.containsExactly(tuple("CE BANESCO", "CE Portal", FROM), tuple("CE BANESCO", "CE App", TO),
					tuple("CE TIGO", "CE Soporte", TO));
	}

	/** The team counts the collaborators on Activo and Licencia, not on Baja; no collaborators is 0. */
	@Test
	void countsTheTeamWithoutBaja() {
		List<ContractEndingProject> projects = service.contractsEndingBetween(FROM, TO);
		assertThat(projects).filteredOn(project -> project.id() == portalId)
			.singleElement()
			.extracting(ContractEndingProject::teamSize)
			.isEqualTo(2L);
		assertThat(projects).filteredOn(project -> project.id() == appId)
			.singleElement()
			.extracting(ContractEndingProject::teamSize)
			.isEqualTo(0L);
	}

	/** A range with nothing inside gives an empty list, not an error. */
	@Test
	void givesNothingWhenNoContractEndsInTheRange() {
		assertThat(service.contractsEndingBetween(FROM.plusDays(1), FROM.plusDays(5))).isEmpty();
	}

	private long insertClient(String name) {
		return jdbc.sql("INSERT INTO client (name) VALUES (:name) RETURNING id")
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private long insertProject(long clientId, String name, LocalDate contractEnd, boolean active) {
		return jdbc.sql("""
				INSERT INTO project (client_id, name, contract_end_date, active)
				VALUES (:client, :name, :contractEnd, :active) RETURNING id""")
			.param("client", clientId)
			.param("name", name)
			.param("contractEnd", contractEnd, Types.DATE)
			.param("active", active)
			.query(Long.class)
			.single();
	}

	private void insertEmployee(String code, String status, long projectId) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, project_id,
				                      on_probation)
				VALUES (:code, :code,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'CE Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = :status),
				        :project, false)""")
			.param("code", code)
			.param("status", status)
			.param("project", projectId)
			.param("hireDate", FROM.minusYears(1), Types.DATE)
			.update();
	}

}
