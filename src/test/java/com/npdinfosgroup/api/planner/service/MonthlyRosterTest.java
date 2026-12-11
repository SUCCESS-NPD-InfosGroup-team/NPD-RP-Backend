package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Who a monthly report counts (SCRUM-265 design, Decision 2), over {@code resource_v}: Baja out, Licencia in,
 * NPD leads in with or without a project, people without a project or of the imported «No especificado» out.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MonthlyRosterTest {

	@Autowired
	private ResourceQueryService resources;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'MR-%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'MR-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'MR %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'MR %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'MR %'").update();
	}

	/** The people of the list, with what Recursos shows of them, and the ones left out. */
	@Test
	void countsThePeopleWithAProject() {
		long position = insert("INSERT INTO job_position (name) VALUES ('MR Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('MR ACME') RETURNING id");
		long portal = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'MR Portal') RETURNING id");
		long unspecifiedClient = insert("INSERT INTO client (name, active) VALUES ('MR No especificado', false) RETURNING id");
		long unspecified = insert("INSERT INTO project (client_id, name, active) VALUES (" + unspecifiedClient
				+ ", 'MR Sin proyecto', false) RETURNING id");
		long lead = insertEmployee("MR-LEAD", position, null, "ACTIVO", null);
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE id = :id").param("id", lead).update();
		long active = insertEmployee("MR-1", position, portal, "ACTIVO", lead);
		long onLeave = insertEmployee("MR-2", position, portal, "LICENCIA", lead);
		insertEmployee("MR-3", position, null, "BAJA", null);
		insertEmployee("MR-4", position, null, "ACTIVO", null);
		insertEmployee("MR-5", position, unspecified, "ACTIVO", null);

		List<RosterPerson> roster = resources.monthlyRoster().stream()
			.filter(person -> person.employeeNumber().startsWith("MR-"))
			.toList();

		assertThat(roster).extracting(RosterPerson::employeeNumber).containsExactly("MR-1", "MR-2", "MR-LEAD");
		assertThat(roster.getFirst()).satisfies(person -> {
			assertThat(person.id()).isEqualTo(active);
			assertThat(person.client()).isEqualTo("MR ACME");
			assertThat(person.project()).isEqualTo("MR Portal");
			assertThat(person.npdLeadName()).isEqualTo("MR-LEAD");
			assertThat(person.assignmentStart()).isNotNull();
			assertThat(person.npdLead()).isFalse();
		});
		assertThat(roster.getLast().npdLead()).isTrue();
		assertThat(resources.findPeople(List.of(onLeave, lead))).extracting(RosterPerson::employeeNumber)
			.containsExactlyInAnyOrder("MR-2", "MR-LEAD");
		assertThat(resources.findPeople(List.of())).isEmpty();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, long position, Long project, String status, Long leader) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id, leader_id, termination_date, termination_reason_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status), :project, :leader, :terminated,
				        CASE WHEN :status = 'BAJA' THEN (SELECT min(id) FROM termination_reason) END)
				RETURNING id""")
			.param("code", code)
			.param("position", position)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.param("leader", leader, Types.BIGINT)
			.param("terminated", "BAJA".equals(status) ? LocalDate.of(2025, 6, 1) : null, Types.DATE)
			.query(Long.class)
			.single();
	}

}
