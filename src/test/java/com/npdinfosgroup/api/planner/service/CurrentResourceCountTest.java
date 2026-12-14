package com.npdinfosgroup.api.planner.service;

import static com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Types;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The «Recursos activos» and «Rol no especificado» counts of the Tablero (SCRUM-256) against the
 * database: Baja out, Licencia and people without a project in, and only people without a role in the
 * client for the second one. Measured as the change the rows of the test make, whatever else the
 * database has.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CurrentResourceCountTest {

	@Autowired
	private ResourceQueryService service;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'CR-%'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'CR %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'CR %'").update();
	}

	/**
	 * Four people: active with a role, active without a role, on Licencia without a role and on Baja
	 * without a role. Three are current and two of them have no role.
	 */
	@Test
	void countsTheCurrentCollaboratorsAndThoseWithoutARole() {
		long current = service.countCurrent(NONE);
		long withoutRole = service.countCurrentWithoutClientRole(NONE);
		long positionId = insert("INSERT INTO job_position (name) VALUES ('CR Analista') RETURNING id");
		long roleId = insert("INSERT INTO client_role (name) VALUES ('CR Developer') RETURNING id");

		insertEmployee("CR-1", positionId, "ACTIVO", roleId);
		insertEmployee("CR-2", positionId, "ACTIVO", null);
		insertEmployee("CR-3", positionId, "LICENCIA", null);
		insertEmployee("CR-4", positionId, "BAJA", null);

		assertThat(service.countCurrent(NONE)).isEqualTo(current + 3);
		assertThat(service.countCurrentWithoutClientRole(NONE)).isEqualTo(withoutRole + 2);
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private void insertEmployee(String code, long positionId, String status, Long roleId) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      client_role_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status), :role)""")
			.param("code", code)
			.param("position", positionId)
			.param("status", status)
			.param("role", roleId, Types.BIGINT)
			.update();
	}

}
