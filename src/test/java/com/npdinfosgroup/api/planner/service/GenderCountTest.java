package com.npdinfosgroup.api.planner.service;

import static com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The counts of the gender chart of the Tablero (SCRUM-110) against the database: one entry per active
 * gender of the catalog, Baja out and Licencia in, and the people with an inactive gender counted in «No
 * especificado», not dropped. Measured as the change the rows of the test make, whatever else the database
 * has.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GenderCountTest {

	@Autowired
	private ResourceQueryService service;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'GC-%'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'GC %'").update();
		jdbc.sql("DELETE FROM gender WHERE code = 'GC_NE'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'GC %'").update();
	}

	/**
	 * Five people: an active woman, a man on Licencia, a woman on Baja, and two active people with an
	 * inactive gender, like an imported «No especificado».
	 */
	@Test
	void countsEachActiveGenderAndTheNotSpecified() {
		Map<String, Long> before = byCode(service.genderHeadcounts(NONE));
		long positionId = insert("INSERT INTO job_position (name) VALUES ('GC Analista') RETURNING id");
		insert("INSERT INTO gender (code, name, active) VALUES ('GC_NE', 'GC No especificado', false) RETURNING id");
		insertEmployee("GC-1", positionId, "F", "ACTIVO");
		insertEmployee("GC-2", positionId, "M", "LICENCIA");
		insertEmployee("GC-3", positionId, "F", "BAJA");
		insertEmployee("GC-4", positionId, "GC_NE", "ACTIVO");
		insertEmployee("GC-5", positionId, "GC_NE", "ACTIVO");

		List<CategoryHeadcountResponse> genders = service.genderHeadcounts(NONE);

		assertThat(genders).extracting(CategoryHeadcountResponse::code).containsExactly("F", "M", "NO_ESPECIFICADO");
		assertThat(genders).extracting(CategoryHeadcountResponse::label)
			.containsExactly("Femenino", "Masculino", "No especificado");
		assertThat(delta(before, genders))
			.containsExactlyInAnyOrderEntriesOf(Map.of("F", 1L, "M", 1L, "NO_ESPECIFICADO", 2L));
		assertThat(genders.stream().mapToLong(CategoryHeadcountResponse::resources).sum())
			.isEqualTo(service.countCurrent(NONE));
	}

	/**
	 * SCRUM-262: the same five people with a new role, counted only with that role and then with the role
	 * and Licencia. Every gender stays, in 0 when nobody matches.
	 */
	@Test
	void countsOnlyThePeopleThatMatchTheFilters() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('GC Analista') RETURNING id");
		long roleId = insert("INSERT INTO client_role (name) VALUES ('GC Tester') RETURNING id");
		insert("INSERT INTO gender (code, name, active) VALUES ('GC_NE', 'GC No especificado', false) RETURNING id");
		insertEmployee("GC-1", positionId, "F", "ACTIVO");
		insertEmployee("GC-2", positionId, "M", "LICENCIA");
		insertEmployee("GC-3", positionId, "F", "BAJA");
		insertEmployee("GC-4", positionId, "GC_NE", "ACTIVO");
		jdbc.sql("UPDATE employee SET client_role_id = :role WHERE code LIKE 'GC-%'").param("role", roleId).update();

		ResourceCountFilter role = new ResourceCountFilter(null, null, roleId, false);
		assertThat(byCode(service.genderHeadcounts(role)))
			.containsExactlyInAnyOrderEntriesOf(Map.of("F", 1L, "M", 1L, "NO_ESPECIFICADO", 1L));
		ResourceCountFilter onLeave = new ResourceCountFilter(null, "LICENCIA", roleId, false);
		assertThat(byCode(service.genderHeadcounts(onLeave)))
			.containsExactlyInAnyOrderEntriesOf(Map.of("F", 0L, "M", 1L, "NO_ESPECIFICADO", 0L));
	}

	private static Map<String, Long> byCode(List<CategoryHeadcountResponse> rows) {
		return rows.stream()
			.collect(Collectors.toMap(CategoryHeadcountResponse::code, CategoryHeadcountResponse::resources));
	}

	private static Map<String, Long> delta(Map<String, Long> before, List<CategoryHeadcountResponse> after) {
		return after.stream()
			.collect(Collectors.toMap(CategoryHeadcountResponse::code,
					row -> row.resources() - before.getOrDefault(row.code(), 0L)));
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private void insertEmployee(String code, long positionId, String gender, String status) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = :gender), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status))""")
			.param("code", code)
			.param("gender", gender)
			.param("position", positionId)
			.param("status", status)
			.update();
	}

}
