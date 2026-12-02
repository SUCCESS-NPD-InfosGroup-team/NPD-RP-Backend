package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Types;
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
 * The employee side of an NPD lead user against PostgreSQL: renaming the record, audited as a resource
 * edit, and the summaries of the user list.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NpdLeadEmployeeServiceTest {

	private static final String ACTOR = "admin@example.com";

	@Autowired
	private NpdLeadEmployeeService service;

	@Autowired
	private JdbcClient jdbc;

	private long positionId;

	private short genderId;

	private short workModeId;

	/** A position of the test and the ids of the seeded catalogs. */
	@BeforeEach
	void createCatalogs() {
		positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('NL Analista') RETURNING id").query(Long.class).single();
		genderId = jdbc.sql("SELECT id FROM gender WHERE code = 'F'").query(Short.class).single();
		workModeId = jdbc.sql("SELECT id FROM work_modality WHERE code = 'VIRTUAL'").query(Short.class).single();
	}

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'NL-%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'NL-%'").update();
		jdbc.sql("DELETE FROM project WHERE name = 'NL Proyecto'").update();
		jdbc.sql("DELETE FROM client WHERE name = 'NL CLIENTE'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'NL Analista'").update();
	}

	/** HU-11 CA-04: the record gets the user's new name, audited. */
	@Test
	void renamesTheRecord() {
		long lead = insertEmployee("NL-1", null, null);

		service.rename(lead, "Kathya Solís Mora", ACTOR);

		assertThat(jdbc.sql("SELECT full_name FROM employee WHERE id = :id").param("id", lead).query(String.class)
			.single()).isEqualTo("Kathya Solís Mora");
		assertThat(jdbc.sql("""
				SELECT old_value || ' -> ' || new_value || ' by ' || actor FROM audit_log
				WHERE entity_type = 'employee' AND entity_id = :id AND field = 'name'""")
			.param("id", lead)
			.query(String.class)
			.single()).isEqualTo("NL-1 -> Kathya Solís Mora by " + ACTOR);
	}

	/** An unknown record is a 404. */
	@Test
	void reportsAnUnknownRecord() {
		assertThatThrownBy(() -> service.rename(999_999L, "Ana", ACTOR)).isInstanceOf(NotFoundException.class);
	}

	/** The summaries of no records are read without a query. */
	@Test
	void summarizesNothing() {
		assertThat(service.summaries(List.of())).isEqualTo(Map.of());
	}

	private long insertEmployee(String code, Long projectId, Long leaderId) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, work_modality_id, hire_date,
				                      status_id, project_id, leader_id, is_npd_lead)
				VALUES (:code, :code, :gender, :position, :workMode, DATE '2024-01-15',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project, :leader, true)
				RETURNING id""")
			.param("code", code)
			.param("gender", genderId)
			.param("position", positionId)
			.param("workMode", workModeId)
			.param("project", projectId, Types.BIGINT)
			.param("leader", leaderId, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
