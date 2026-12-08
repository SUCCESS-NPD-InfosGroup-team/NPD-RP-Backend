package com.npdinfosgroup.api.history.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
 * V19 (SCRUM-251): the incident type as a code, and an incident that needs every field of its form.
 * <p>
 * The conversion runs when V19 is applied, so this test migrates a schema of its own up to V18, inserts
 * incidents with free-text types and only then applies V19.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IncidentTypeMigrationTest {

	private static final String SCHEMA = "incident_type_migration_test";

	@Autowired
	private PostgreSQLContainer postgres;

	private JdbcClient jdbc;

	private long employeeId;

	/** Migrates the schema to V18, logs one incident per kind of free-text type, then applies V19. */
	@BeforeAll
	void migrateWithIncidents() {
		String url = postgres.getJdbcUrl();
		DriverManagerDataSource dataSource = new DriverManagerDataSource(
				url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA, postgres.getUsername(),
				postgres.getPassword());
		jdbc = JdbcClient.create(dataSource);
		flyway(dataSource, "18").migrate();

		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('QA') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES ('IT-1', 'IT-1', (SELECT id FROM gender WHERE code = 'F'), :position, DATE '2024-11-04',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""").param("position", positionId).query(Long.class).single();
		jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, title, description, incident_type,
				                           incident_severity, created_by)
				VALUES (:id, 'INCIDENT', current_date, 'Asistencia', 'd', 'Asistencia', 'LOW', 'test'),
				       (:id, 'INCIDENT', current_date, 'Conducta', 'd', 'Conducta', 'LOW', 'test'),
				       (:id, 'INCIDENT', current_date, 'Calidad', 'd', 'Calidad del trabajo', 'LOW', 'test'),
				       (:id, 'INCIDENT', current_date, 'Libre', 'd', 'Llegada tarde', 'LOW', 'test'),
				       (:id, 'INCIDENT', current_date, 'Sin tipo', 'd', null, 'LOW', 'test')""")
			.param("id", employeeId)
			.update();

		flyway(dataSource, "19").migrate();
	}

	/** Drops the schema of the test. */
	@AfterAll
	void dropSchema() {
		jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
	}

	/** The three known labels keep their meaning; any other text, or none, becomes OTHER. */
	@Test
	void convertsTheLabelsToCodes() {
		Map<String, String> typeByTitle = jdbc.sql("SELECT title, incident_type FROM history_entry WHERE type = 'INCIDENT'")
			.query((rs, row) -> Map.entry(rs.getString(1), rs.getString(2)))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

		assertThat(typeByTitle).containsExactlyInAnyOrderEntriesOf(Map.of("Asistencia", "ATTENDANCE", "Conducta",
				"CONDUCT", "Calidad", "WORK_QUALITY", "Libre", "OTHER", "Sin tipo", "OTHER"));
	}

	/** A free-text type, or an incident without type or description, is refused by the database. */
	@Test
	void refusesIncompleteIncidents() {
		List<String> invalid = List.of(
				"INSERT INTO history_entry (employee_id, type, event_date, title, description, incident_type,"
						+ " incident_severity, created_by) VALUES (:id, 'INCIDENT', current_date, 't', 'd',"
						+ " 'Asistencia', 'LOW', 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, title, description, incident_severity,"
						+ " created_by) VALUES (:id, 'INCIDENT', current_date, 't', 'd', 'LOW', 'test')",
				"INSERT INTO history_entry (employee_id, type, event_date, title, incident_type, incident_severity,"
						+ " created_by) VALUES (:id, 'INCIDENT', current_date, 't', 'OTHER', 'LOW', 'test')");

		invalid.forEach(sql -> assertThatThrownBy(() -> jdbc.sql(sql).param("id", employeeId).update())
			.as(sql)
			.isInstanceOf(DataIntegrityViolationException.class));
	}

	/** A complete incident with a code is accepted. */
	@Test
	void acceptsACompleteIncident() {
		int inserted = jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, title, description, incident_type,
				                           incident_severity, created_by)
				VALUES (:id, 'INCIDENT', current_date, 'Ausencia', 'Sin aviso', 'WORK_QUALITY', 'HIGH', 'test')""")
			.param("id", employeeId)
			.update();

		assertThat(inserted).isEqualTo(1);
	}

	private Flyway flyway(DriverManagerDataSource dataSource, String target) {
		return Flyway.configure()
			.dataSource(dataSource)
			.schemas(SCHEMA)
			.locations("classpath:db/migration")
			.target(target)
			.load();
	}

}
