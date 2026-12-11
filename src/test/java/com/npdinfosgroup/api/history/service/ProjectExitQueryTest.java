package com.npdinfosgroup.api.history.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.dto.response.ProjectExit;
import com.npdinfosgroup.api.planner.dto.request.MemberRef;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersRequest;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.service.ProjectMembershipService;
import com.npdinfosgroup.api.planner.service.ResourceUpdateService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The departures of the monthly report read from the audit log (SCRUM-265 design, Decision 1), written by
 * the real planner services: a Baja and a «Quitar del proyecto» are exits with the client, project and NPD
 * lead left; a change of project and the rows outside the period are not.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProjectExitQueryTest {

	@Autowired
	private AuditQueryService audit;

	@Autowired
	private ResourceUpdateService updates;

	@Autowired
	private ProjectMembershipService memberships;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private Clock clock;

	private long positionId;

	private long projectId;

	private long leaderId;

	/** A client with a project and an NPD lead. */
	@BeforeEach
	void createProject() {
		positionId = insert("INSERT INTO job_position (name) VALUES ('PE Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('PE ACME') RETURNING id");
		projectId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'PE Portal') RETURNING id");
		leaderId = insertEmployee("PE-L", null);
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE id = :id").param("id", leaderId).update();
	}

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee' AND entity_id IN "
				+ "(SELECT id FROM employee WHERE code LIKE 'PE-%')").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'PE-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'PE %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'PE %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'PE %'").update();
		jdbc.sql("DELETE FROM termination_reason WHERE code LIKE 'PE_%'").update();
	}

	/** A Baja from the resource detail is an exit with its reason and what the person left. */
	@Test
	void readsABajaWithItsReason() {
		long resignation = insert("""
				INSERT INTO termination_reason (code, name) VALUES ('PE_RENUNCIA', 'PE Renuncia voluntaria')
				RETURNING id""");
		long employee = insertEmployee("PE-1", projectId);
		Instant from = Instant.now(clock);

		updates.terminate(new TerminateResourceCommand(employee, versionOf(employee), LocalDate.now(clock),
				(short) resignation, "tester"));

		assertThat(exitsOf(employee, from)).singleElement().satisfies(exit -> {
			assertThat(exit.client()).isEqualTo("PE ACME");
			assertThat(exit.project()).isEqualTo("PE Portal");
			assertThat(exit.npdLead()).isEqualTo("PE-L");
			assertThat(exit.terminationReason()).isEqualTo("PE Renuncia voluntaria");
		});
	}

	/** «Quitar del proyecto» is an exit without a termination reason. */
	@Test
	void readsARemovalFromTheProject() {
		long employee = insertEmployee("PE-2", projectId);
		Instant from = Instant.now(clock);

		memberships.remove(new RemoveMembersCommand(projectId,
				new RemoveMembersRequest(List.of(new MemberRef(employee, versionOf(employee)))), "tester"));

		assertThat(exitsOf(employee, from)).singleElement().satisfies(exit -> {
			assertThat(exit.project()).isEqualTo("PE Portal");
			assertThat(exit.terminationReason()).isNull();
		});
	}

	/**
	 * A new project or a change of project is not an exit, two exits of one person are two, and the rows
	 * outside the period are left out.
	 */
	@Test
	void keepsOnlyTheExitsOfThePeriod() {
		long employee = insertEmployee("PE-3", projectId);
		Instant start = Instant.parse("2031-03-01T05:00:00Z");
		auditRow(employee, "assignment.project", null, "PE Portal", start.plusSeconds(10));
		auditRow(employee, "assignment.project", "PE Portal", "PE Otro", start.plusSeconds(20));
		auditRow(employee, "assignment.project", "PE Otro", null, start.plusSeconds(30));
		auditRow(employee, "assignment.client", "PE ACME", null, start.plusSeconds(30));
		auditRow(employee, "assignment.project", null, "PE Portal", start.plusSeconds(40));
		auditRow(employee, "assignment.project", "PE Portal", null, start.plusSeconds(50));
		auditRow(employee, "assignment.project", "PE Portal", null, start.minusSeconds(1));
		auditRow(employee, "assignment.project", "PE Portal", null, start.plusSeconds(3600));

		List<ProjectExit> exits = audit.projectExits(start, start.plusSeconds(3600)).stream()
			.filter(exit -> exit.employeeId() == employee)
			.toList();

		assertThat(exits).extracting(ProjectExit::project).containsExactly("PE Otro", "PE Portal");
		assertThat(exits.getFirst().client()).isEqualTo("PE ACME");
		assertThat(exits.getLast().client()).isNull();
	}

	private List<ProjectExit> exitsOf(long employee, Instant from) {
		return audit.projectExits(from, Instant.now(clock).plusSeconds(1)).stream()
			.filter(exit -> exit.employeeId() == employee)
			.toList();
	}

	private int versionOf(long employee) {
		return jdbc.sql("SELECT version FROM employee WHERE id = :id").param("id", employee).query(Integer.class).single();
	}

	private void auditRow(long employee, String field, String oldValue, String newValue, Instant at) {
		jdbc.sql("""
				INSERT INTO audit_log (entity_type, entity_id, action, field, old_value, new_value, actor, occurred_at)
				VALUES ('employee', :id, 'UPDATE', :field, :old, :new, 'tester', :at)""")
			.param("id", employee)
			.param("field", field)
			.param("old", oldValue, Types.VARCHAR)
			.param("new", newValue, Types.VARCHAR)
			.param("at", java.sql.Timestamp.from(at))
			.update();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, Long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id, leader_id, work_modality_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project, :leader,
				        (SELECT min(id) FROM work_modality))
				RETURNING id""")
			.param("code", code)
			.param("position", positionId)
			.param("project", project, Types.BIGINT)
			.param("leader", project == null ? null : leaderId, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
