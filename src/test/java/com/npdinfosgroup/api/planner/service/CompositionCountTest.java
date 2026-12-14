package com.npdinfosgroup.api.planner.service;

import static com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.RoleHeadcountResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The counts of the charts by status, situation and role of the Tablero (SCRUM-258) against the database:
 * Baja in the statuses and out of the rest, Licencia in, an NPD lead without a project apart from «Sin
 * proyecto», people without a role out of the roles. Measured as the change the rows of the test make,
 * whatever else the database has.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CompositionCountTest {

	@Autowired
	private ResourceQueryService service;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'CC-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'CC %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'CC %'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'CC %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'CC %'").update();
		jdbc.sql("DELETE FROM resource_status WHERE code = 'CC_PAUSA'").update();
	}

	/**
	 * Six people: three active on a project (one with its end date passed), one active without a project,
	 * one NPD lead without a project, one on Licencia and one on Baja; three roles, two of them tied.
	 */
	@Test
	void countsEachChartOnceAndTheTotalsAgree() {
		Map<String, Long> statusesBefore = byCode(service.statusHeadcounts(NONE));
		Map<String, Long> situationsBefore = byCode(service.situationHeadcounts(NONE));
		long positionId = insert("INSERT INTO job_position (name) VALUES ('CC Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('CC ACME') RETURNING id");
		long projectId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId
				+ ", 'CC Portal') RETURNING id");
		long qa = insert("INSERT INTO client_role (name) VALUES ('CC QA Funcional') RETURNING id");
		long tester = insert("INSERT INTO client_role (name) VALUES ('CC Tester') RETURNING id");
		long architect = insert("INSERT INTO client_role (name) VALUES ('CC Arquitecto') RETURNING id");
		insert("INSERT INTO resource_status (code, name, active) VALUES ('CC_PAUSA', 'CC Pausa', false) RETURNING id");

		insertEmployee("CC-1", positionId, "ACTIVO", projectId, qa, null);
		insertEmployee("CC-2", positionId, "ACTIVO", null, qa, null);
		insertEmployee("CC-3", positionId, "LICENCIA", projectId, tester, null);
		insertEmployee("CC-4", positionId, "BAJA", null, qa, null);
		insertEmployee("CC-5", positionId, "ACTIVO", null, null, null);
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE code = 'CC-5'").update();
		insertEmployee("CC-6", positionId, "ACTIVO", projectId, architect, LocalDate.now().minusDays(10));

		List<CategoryHeadcountResponse> statuses = service.statusHeadcounts(NONE);
		assertThat(statuses).extracting(CategoryHeadcountResponse::code)
			.containsSubsequence("ACTIVO", "LICENCIA", "BAJA", "CC_PAUSA");
		assertThat(delta(statusesBefore, statuses)).containsEntry("ACTIVO", 4L)
			.containsEntry("LICENCIA", 1L)
			.containsEntry("BAJA", 1L)
			.containsEntry("CC_PAUSA", 0L);

		List<CategoryHeadcountResponse> situations = service.situationHeadcounts(NONE);
		assertThat(delta(situationsBefore, situations)).containsExactlyInAnyOrderEntriesOf(Map.of("ASIGNADO", 2L,
				"PENDIENTE_CONFIRMACION", 1L, "SIN_PROYECTO", 1L, "LIDER_NPD", 1L));
		assertThat(situations.stream().mapToLong(CategoryHeadcountResponse::resources).sum())
			.isEqualTo(service.countCurrent(NONE));

		List<RoleHeadcountResponse> roles = service.roleHeadcounts(NONE);
		assertThat(roles).filteredOn(role -> role.name().startsWith("CC "))
			.extracting(RoleHeadcountResponse::id, RoleHeadcountResponse::name, RoleHeadcountResponse::resources)
			.containsExactly(tuple(qa, "CC QA Funcional", 2L), tuple(architect, "CC Arquitecto", 1L),
					tuple(tester, "CC Tester", 1L));
		assertThat(roles.stream().mapToLong(RoleHeadcountResponse::resources).sum()
				+ service.countCurrentWithoutClientRole(NONE)).isEqualTo(service.countCurrent(NONE));
	}

	/**
	 * SCRUM-262: the same six people, counted with each filter: the client, the status, a role and without
	 * a role. Every status stays in the status chart, in 0 when nobody matches.
	 */
	@Test
	void countsOnlyThePeopleThatMatchTheFilters() {
		long withoutRoleBefore = service.countCurrent(new ResourceCountFilter(null, null, null, true));
		long positionId = insert("INSERT INTO job_position (name) VALUES ('CC Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('CC ACME') RETURNING id");
		long projectId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId
				+ ", 'CC Portal') RETURNING id");
		long qa = insert("INSERT INTO client_role (name) VALUES ('CC QA Funcional') RETURNING id");
		long tester = insert("INSERT INTO client_role (name) VALUES ('CC Tester') RETURNING id");
		insertEmployee("CC-1", positionId, "ACTIVO", projectId, qa, null);
		insertEmployee("CC-2", positionId, "ACTIVO", null, qa, null);
		insertEmployee("CC-3", positionId, "LICENCIA", projectId, tester, null);
		insertEmployee("CC-4", positionId, "BAJA", null, qa, null);
		insertEmployee("CC-5", positionId, "ACTIVO", projectId, null, LocalDate.now().minusDays(10));

		ResourceCountFilter client = new ResourceCountFilter(clientId, null, null, false);
		assertThat(service.countCurrent(client)).isEqualTo(3);
		assertThat(service.countCurrentWithoutClientRole(client)).isEqualTo(1);
		assertThat(service.clientHeadcounts(client)).extracting(ClientHeadcountResponse::id)
			.containsExactly(clientId);
		assertThat(byCode(service.situationHeadcounts(client))).containsEntry("ASIGNADO", 2L)
			.containsEntry("PENDIENTE_CONFIRMACION", 1L)
			.containsEntry("SIN_PROYECTO", 0L);
		assertThat(byCode(service.statusHeadcounts(client))).containsEntry("ACTIVO", 2L)
			.containsEntry("LICENCIA", 1L)
			.containsEntry("BAJA", 0L);

		ResourceCountFilter onLeave = new ResourceCountFilter(clientId, "LICENCIA", null, false);
		assertThat(service.roleHeadcounts(onLeave)).extracting(RoleHeadcountResponse::id).containsExactly(tester);

		ResourceCountFilter role = new ResourceCountFilter(null, null, qa, false);
		assertThat(service.countCurrent(role)).isEqualTo(2);
		assertThat(service.countCurrentWithoutClientRole(role)).isZero();
		assertThat(byCode(service.statusHeadcounts(role))).containsEntry("ACTIVO", 2L)
			.containsEntry("LICENCIA", 0L)
			.containsEntry("BAJA", 1L);

		ResourceCountFilter withoutRole = new ResourceCountFilter(null, null, null, true);
		assertThat(service.countCurrent(withoutRole)).isEqualTo(withoutRoleBefore + 1)
			.isEqualTo(service.countCurrentWithoutClientRole(NONE));
		assertThat(service.roleHeadcounts(withoutRole)).isEmpty();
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

	private void insertEmployee(String code, long positionId, String status, Long projectId, Long roleId,
			LocalDate projectEnd) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id, client_role_id, project_end_date)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status), :project, :role, :projectEnd)""")
			.param("code", code)
			.param("position", positionId)
			.param("status", status)
			.param("project", projectId, Types.BIGINT)
			.param("role", roleId, Types.BIGINT)
			.param("projectEnd", projectEnd, Types.DATE)
			.update();
	}

}
