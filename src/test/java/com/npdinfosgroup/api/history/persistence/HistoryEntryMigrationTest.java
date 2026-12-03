package com.npdinfosgroup.api.history.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * V18 (SCRUM-254): the table of the history entries, its rules per type and the "Rol inicial" of the
 * employees that already exist.
 * <p>
 * The backfill runs when V18 is applied, and the shared test database has no employees by then. So this
 * test migrates a schema of its own up to V17, inserts two employees and only then applies V18.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HistoryEntryMigrationTest {

	private static final String SCHEMA = "history_migration_test";

	private static final LocalDate PLACED_HIRED = LocalDate.of(2024, 11, 4);

	private static final LocalDate UNPLACED_HIRED = LocalDate.of(2025, 3, 10);

	@Autowired
	private PostgreSQLContainer postgres;

	private JdbcClient jdbc;

	private long placedId;

	private long unplacedId;

	/** Migrates the schema to V17, inserts one employee with project and role and one without, then V18. */
	@BeforeAll
	void migrateWithEmployees() {
		String url = postgres.getJdbcUrl();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA, postgres.getUsername(),
				postgres.getPassword());
		jdbc = JdbcClient.create(dataSource);
		flyway(dataSource, "17").migrate();

		long positionId = insert("INSERT INTO job_position (name) VALUES ('QA') RETURNING id");
		long roleId = insert("INSERT INTO client_role (name) VALUES ('QA Funcional') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('CAJA DE AHORROS') RETURNING id");
		long projectId = insert(
				"INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'Caja de Ahorros') RETURNING id");
		placedId = insertEmployee("HM-1", positionId, PLACED_HIRED, (short) 2, projectId, roleId);
		unplacedId = insertEmployee("HM-2", positionId, UNPLACED_HIRED, null, null, null);

		flyway(dataSource, "18").migrate();
	}

	/** Drops the schema of the test. */
	@AfterAll
	void dropSchema() {
		jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
	}

	/** Each employee gets one "Rol inicial" on their hire date, with today's role, level, client and project. */
	@Test
	void backfillsTheInitialRoleOfEveryEmployee() {
		Map<String, Object> placed = initialRoleOf(placedId);
		assertThat(placed).containsEntry("event_date", Date.valueOf(PLACED_HIRED))
			.containsEntry("new_role", "QA Funcional")
			.containsEntry("new_level", 2)
			.containsEntry("client_name", "CAJA DE AHORROS")
			.containsEntry("project_name", "Caja de Ahorros")
			.containsEntry("created_by", "system");
		assertThat(placed.get("previous_role")).isNull();
		assertThat(placed.get("previous_level")).isNull();

		Map<String, Object> unplaced = initialRoleOf(unplacedId);
		assertThat(unplaced).containsEntry("event_date", Date.valueOf(UNPLACED_HIRED));
		assertThat(unplaced.get("new_role")).isNull();
		assertThat(unplaced.get("client_name")).isNull();
		assertThat(unplaced.get("project_name")).isNull();
	}

	/** A row that misses what the card of its type needs is refused by the database. */
	@Test
	void refusesEntriesWithoutTheirRequiredColumns() {
		List<String> invalid = List.of(
				"INSERT INTO history_entry (employee_id, type, event_date, evaluation_kind, talent_review_id, created_by)"
						+ " VALUES (:id, 'EVALUATION', current_date, 'PROBATION', 1, 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, evaluation_kind, talent_review_id, rating,"
						+ " created_by) VALUES (:id, 'EVALUATION', current_date, 'ADDITIONAL', 1, 6, 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, title, created_by)"
						+ " VALUES (:id, 'RECOGNITION', current_date, 'Reconocimiento', 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, title, incident_type, created_by)"
						+ " VALUES (:id, 'INCIDENT', current_date, 'Ausencia', 'Asistencia', 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, initial_role, created_by)"
						+ " VALUES (:id, 'ROLE_CHANGE', current_date, null, 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, created_by)"
						+ " VALUES (:id, 'NOTE', current_date, 'test')");

		invalid.forEach(sql -> assertThatThrownBy(() -> jdbc.sql(sql).param("id", placedId).update())
			.as(sql)
			.isInstanceOf(DataIntegrityViolationException.class));
	}

	/** A complete entry of each type is accepted. */
	@Test
	void acceptsCompleteEntries() {
		int inserted = jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, title, description, evaluation_kind,
				                           talent_review_id, rating, incident_type, incident_severity, initial_role,
				                           created_by)
				VALUES (:id, 'EVALUATION', current_date, null, null, 'ADDITIONAL', 1, 4, null, null, null, 'test'),
				       (:id, 'RECOGNITION', current_date, 'Reconocimiento', 'Buen trabajo', null, null, null, null,
				        null, null, 'test'),
				       (:id, 'INCIDENT', current_date, 'Ausencia', null, null, null, null, null, 'MEDIUM', null, 'test'),
				       (:id, 'ROLE_CHANGE', current_date, null, null, null, null, null, null, null, false, 'test')""")
			.param("id", unplacedId)
			.update();

		assertThat(inserted).isEqualTo(4);
	}

	/** Deleting an employee deletes their history with them. */
	@Test
	void deletesTheHistoryWithTheEmployee() {
		long positionId = jdbc.sql("SELECT job_position_id FROM employee WHERE id = :id")
			.param("id", placedId)
			.query(Long.class)
			.single();
		long deletedId = insertEmployee("HM-3", positionId, PLACED_HIRED, null, null, null);
		jdbc.sql("INSERT INTO history_entry (employee_id, type, event_date, initial_role, created_by)"
				+ " VALUES (:id, 'ROLE_CHANGE', current_date, true, 'test')")
			.param("id", deletedId)
			.update();

		jdbc.sql("DELETE FROM employee WHERE id = :id").param("id", deletedId).update();

		assertThat(jdbc.sql("SELECT count(*) FROM history_entry WHERE employee_id = :id")
			.param("id", deletedId)
			.query(Long.class)
			.single()).isZero();
	}

	private Flyway flyway(DriverManagerDataSource dataSource, String target) {
		return Flyway.configure()
			.dataSource(dataSource)
			.schemas(SCHEMA)
			.locations("classpath:db/migration")
			.target(target)
			.load();
	}

	private Map<String, Object> initialRoleOf(long employeeId) {
		return jdbc.sql("SELECT * FROM history_entry WHERE employee_id = :id AND type = 'ROLE_CHANGE'"
				+ " AND initial_role")
			.param("id", employeeId)
			.query()
			.singleRow();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, long positionId, LocalDate hired, Short level, Long projectId,
			Long roleId) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id, client_role_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, :level, :hired,
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project, :role)
				RETURNING id""")
			.param("code", code)
			.param("position", positionId)
			.param("level", level, Types.SMALLINT)
			.param("hired", hired)
			.param("project", projectId, Types.BIGINT)
			.param("role", roleId, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
