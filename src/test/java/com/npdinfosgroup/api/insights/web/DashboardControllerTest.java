package com.npdinfosgroup.api.insights.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import java.sql.Types;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.insights.dto.CategoryResources;
import com.npdinfosgroup.api.insights.dto.DashboardIndicators;
import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.insights.dto.RoleResources;
import com.npdinfosgroup.api.planner.dto.request.UpcomingEventType;
import com.npdinfosgroup.api.planner.dto.response.UpcomingEventResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The Tablero summary through the API (SCRUM-256, SCRUM-110), end to end: the JSON the frontend reads and
 * who can read it. The counting rules are tested in {@code RosterEntryRepositoryTest},
 * {@code CurrentResourceCountTest}, {@code CompositionCountTest}, {@code GenderCountTest},
 * {@code UpcomingEventSpecificationsTest} and {@code DashboardServiceTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class DashboardControllerTest {

	private static final String SUMMARY = "/api/v1/insights/dashboard/summary";

	private static final String ADMIN = "operations-administrator";

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'DC-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'DC %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'DC %'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'DC %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'DC %'").update();
	}

	/**
	 * Two clients with collaborators (one internal), one person on Baja and one person of an inactive
	 * client, like the imported «No especificado»: the JSON has both active clients with their counts and
	 * flags, and the cards grow by what the test adds, whatever else the database has. The inactive client
	 * is neither a bar nor a client of the card, but its person is an active resource.
	 */
	@Test
	void summarisesTheClientsAndTheCards() {
		DashboardIndicators before = read().indicators();
		long positionId = insert("INSERT INTO job_position (name) VALUES ('DC Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('DC ACME') RETURNING id");
		long npd = insert("INSERT INTO client (name, is_internal) VALUES ('DC NPD', true) RETURNING id");
		long portal = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'DC Portal') RETURNING id");
		long admin = insert("INSERT INTO project (client_id, name) VALUES (" + npd + ", 'DC Admin') RETURNING id");
		insertEmployee("DC-1", positionId, portal, "ACTIVO");
		insertEmployee("DC-2", positionId, portal, "LICENCIA");
		insertEmployee("DC-3", positionId, portal, "BAJA");
		insertEmployee("DC-4", positionId, admin, "ACTIVO");
		long unspecified = insert("INSERT INTO client (name, active) VALUES ('DC No especificado', false) RETURNING id");
		long none = insert("INSERT INTO project (client_id, name, active) VALUES (" + unspecified
				+ ", 'DC Sin proyecto', false) RETURNING id");
		insertEmployee("DC-5", positionId, none, "ACTIVO");

		summary(ADMIN).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.clients[?(@.name == 'DC ACME')].id").isEqualTo(List.of((int) acme))
			.jsonPath("$.clients[?(@.name == 'DC ACME')].resources").isEqualTo(List.of(2))
			.jsonPath("$.clients[?(@.name == 'DC ACME')].internal").isEqualTo(List.of(false))
			.jsonPath("$.clients[?(@.name == 'DC NPD')].resources").isEqualTo(List.of(1))
			.jsonPath("$.clients[?(@.name == 'DC NPD')].internal").isEqualTo(List.of(true))
			.jsonPath("$.indicators.internalClients[?(@ == 'DC NPD')]").isEqualTo(List.of("DC NPD"))
			.jsonPath("$.clients[?(@.name == 'DC No especificado')]").isEmpty();
		DashboardSummaryResponse after = read();
		assertThat(after.indicators().activeResources()).isEqualTo(before.activeResources() + 4);
		assertThat(after.indicators().withoutClientRole()).isEqualTo(before.withoutClientRole() + 4);
		assertThat(after.indicators().clients()).isEqualTo(before.clients() + 2).isEqualTo(after.clients().size());
		assertThat(after.indicators().activeProjects()).isEqualTo(before.activeProjects() + 2);
		assertThat(after.indicators().withoutClientRolePercent()).isBetween(0, 100);
	}

	/**
	 * SCRUM-258: one active person with a role on a project, one on Baja with the same role and an NPD lead
	 * without a project nor role. The statuses count the Baja, the situations and roles do not, the lead is
	 * Líder NPD, and the totals agree with «Recursos activos», whatever else the database has.
	 */
	@Test
	void summarisesTheStatusSituationAndRoleCharts() {
		DashboardSummaryResponse before = read();
		long positionId = insert("INSERT INTO job_position (name) VALUES ('DC Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('DC ACME') RETURNING id");
		long portal = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'DC Portal') RETURNING id");
		long tester = insert("INSERT INTO client_role (name) VALUES ('DC Tester') RETURNING id");
		insertEmployee("DC-1", positionId, portal, "ACTIVO");
		insertEmployee("DC-2", positionId, portal, "BAJA");
		insertEmployee("DC-3", positionId, null, "ACTIVO");
		jdbc.sql("UPDATE employee SET client_role_id = :role WHERE code IN ('DC-1', 'DC-2')").param("role", tester)
			.update();
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE code = 'DC-3'").update();

		summary(ADMIN).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.situations[*].code")
			.isEqualTo(List.of("ASIGNADO", "PENDIENTE_CONFIRMACION", "SIN_PROYECTO", "LIDER_NPD"))
			.jsonPath("$.situations[3].label").isEqualTo("Líder NPD")
			.jsonPath("$.roles[?(@.name == 'DC Tester')].id").isEqualTo(List.of((int) tester))
			.jsonPath("$.roles[?(@.name == 'DC Tester')].resources").isEqualTo(List.of(1));
		DashboardSummaryResponse after = read();
		assertThat(countOf(after.statuses(), "ACTIVO")).isEqualTo(countOf(before.statuses(), "ACTIVO") + 2);
		assertThat(countOf(after.statuses(), "BAJA")).isEqualTo(countOf(before.statuses(), "BAJA") + 1);
		assertThat(countOf(after.situations(), "ASIGNADO")).isEqualTo(countOf(before.situations(), "ASIGNADO") + 1);
		assertThat(countOf(after.situations(), "LIDER_NPD")).isEqualTo(countOf(before.situations(), "LIDER_NPD") + 1);
		long activeResources = after.indicators().activeResources();
		assertThat(after.situations().stream().mapToLong(CategoryResources::resources).sum()).isEqualTo(activeResources);
		assertThat(after.roles().stream().mapToLong(RoleResources::resources).sum()
				+ after.indicators().withoutClientRole()).isEqualTo(activeResources);
	}

	/**
	 * SCRUM-110: an active woman and a man on Baja. The gender chart has the catalog genders and «No
	 * especificado» in order, counts the woman and not the Baja, and adds up to «Recursos activos».
	 */
	@Test
	void summarisesTheGenderChart() {
		DashboardSummaryResponse before = read();
		long positionId = insert("INSERT INTO job_position (name) VALUES ('DC Analista') RETURNING id");
		insertEmployee("DC-1", positionId, null, "ACTIVO");
		insertEmployee("DC-2", positionId, null, "BAJA");
		jdbc.sql("UPDATE employee SET gender_id = (SELECT id FROM gender WHERE code = 'M') WHERE code = 'DC-2'")
			.update();

		summary(ADMIN).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.genders[*].code").isEqualTo(List.of("F", "M", "NO_ESPECIFICADO"))
			.jsonPath("$.genders[*].label").isEqualTo(List.of("Femenino", "Masculino", "No especificado"));
		DashboardSummaryResponse after = read();
		assertThat(countOf(after.genders(), "F")).isEqualTo(countOf(before.genders(), "F") + 1);
		assertThat(countOf(after.genders(), "M")).isEqualTo(countOf(before.genders(), "M"));
		assertThat(after.genders().stream().mapToLong(CategoryResources::resources).sum())
			.isEqualTo(after.indicators().activeResources());
	}

	/**
	 * SCRUM-260: an active person and a person on Baja, both hired 80 days ago and on probation, so their
	 * probation ends in 10 days. Only the active one is a row, with the fields of «Arribos próximos»; no
	 * row is a vacation start or a pending confirmation, and the card is the number of rows.
	 */
	@Test
	void listsTheUpcomingEnds() {
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		long positionId = insert("INSERT INTO job_position (name) VALUES ('DC Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('DC ACME') RETURNING id");
		long portal = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'DC Portal') RETURNING id");
		insertEmployee("DC-1", positionId, portal, "ACTIVO");
		insertEmployee("DC-2", positionId, portal, "BAJA");
		jdbc.sql("""
				UPDATE employee SET on_probation = true, hire_date = :hired
				WHERE code IN ('DC-1', 'DC-2')""")
			.param("hired", today.minusDays(80))
			.update();

		DashboardSummaryResponse summary = read();

		assertThat(summary.upcomingEnds()).filteredOn(end -> end.resource() != null
				&& end.resource().employeeNumber().startsWith("DC-"))
			.singleElement()
			.satisfies(end -> {
				assertThat(end.type()).isEqualTo(UpcomingEventType.PROBATION_END);
				assertThat(end.resource().employeeNumber()).isEqualTo("DC-1");
				assertThat(end.date()).isEqualTo(today.plusDays(10));
				assertThat(end.daysRemaining()).isEqualTo(10);
				assertThat(end.client().name()).isEqualTo("DC ACME");
				assertThat(end.project().name()).isEqualTo("DC Portal");
			});
		assertThat(summary.upcomingEnds()).extracting(UpcomingEventResponse::type)
			.doesNotContain(UpcomingEventType.VACATION_START, UpcomingEventType.PENDING_CONFIRMATION);
		assertThat(summary.indicators().dueIn30Days()).isEqualTo(summary.upcomingEnds().size());
	}

	/**
	 * SCRUM-262: two clients with a tester each, plus one more person on Licencia with that role in ACME.
	 * Filtered by ACME every figure shrinks to its people and its one project (CA-01); the tester bar
	 * filtered by ACME equals the total of Recursos with the drill-down parameters (CA-03).
	 */
	@Test
	void summarisesOnlyThePeopleThatMatchTheFilters() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('DC Analista') RETURNING id");
		long acme = insert("INSERT INTO client (name) VALUES ('DC ACME') RETURNING id");
		long beta = insert("INSERT INTO client (name) VALUES ('DC BETA') RETURNING id");
		long portal = insert("INSERT INTO project (client_id, name) VALUES (" + acme + ", 'DC Portal') RETURNING id");
		long app = insert("INSERT INTO project (client_id, name) VALUES (" + beta + ", 'DC App') RETURNING id");
		long tester = insert("INSERT INTO client_role (name) VALUES ('DC Tester') RETURNING id");
		insertEmployee("DC-1", positionId, portal, "ACTIVO");
		insertEmployee("DC-2", positionId, portal, "LICENCIA");
		insertEmployee("DC-3", positionId, portal, "ACTIVO");
		insertEmployee("DC-4", positionId, app, "ACTIVO");
		jdbc.sql("UPDATE employee SET client_role_id = :role WHERE code IN ('DC-1', 'DC-2', 'DC-4')")
			.param("role", tester)
			.update();

		summary(ADMIN, "?clientId=" + acme).expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.clients[*].name").isEqualTo(List.of("DC ACME"))
			.jsonPath("$.indicators.activeResources").isEqualTo(3)
			.jsonPath("$.indicators.activeProjects").isEqualTo(1)
			.jsonPath("$.indicators.withoutClientRole").isEqualTo(1)
			.jsonPath("$.roles[*].resources").isEqualTo(List.of(2))
			.jsonPath("$.statuses[*].code").isEqualTo(List.of("ACTIVO", "LICENCIA", "BAJA"))
			.jsonPath("$.statuses[*].resources").isEqualTo(List.of(2, 1, 0));
		summary(ADMIN, "?clientId=" + acme + "&status=licencia").expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.indicators.activeResources").isEqualTo(1);
		client.get()
			.uri("/api/v1/planner/resources?clientId=" + acme + "&clientRoleId=" + tester
					+ "&status=ACTIVO&status=LICENCIA")
			.header(AUTHORIZATION, "Bearer " + ADMIN)
			.exchange()
			.expectStatus()
			.isOk()
			.expectBody()
			.jsonPath("$.page.totalElements").isEqualTo(2);
	}

	/** Decision 3: an unknown status, or a role with «No especificado», is a 400 with its field. */
	@Test
	void rejectsTheInvalidFilters() {
		summary(ADMIN, "?status=PAUSA").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
			.jsonPath("$.errors[0].field").isEqualTo("status")
			.jsonPath("$.errors[0].message").isEqualTo("Selecciona uno de los estados: Activo, Licencia o Baja.");
		summary(ADMIN, "?clientRoleId=1&withoutClientRole=true").expectStatus()
			.isBadRequest()
			.expectBody()
			.jsonPath("$.errors[0].field").isEqualTo("withoutClientRole")
			.jsonPath("$.errors[0].message").isEqualTo("Elige un rol o «No especificado», no ambos.");
	}

	/** CA-08: every other role gets 403. */
	@ParameterizedTest
	@ValueSource(strings = { "npd-leader", "customer-success", "guest" })
	void forbidsTheOtherRoles(String role) {
		summary(role).expectStatus().isForbidden().expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
	}

	/** CA-08: without a token, 401. */
	@Test
	void requiresAToken() {
		client.get().uri(SUMMARY).exchange().expectStatus().isUnauthorized().expectBody().jsonPath("$.code")
			.isEqualTo("UNAUTHORIZED");
	}

	private DashboardSummaryResponse read() {
		return summary(ADMIN).expectStatus().isOk().expectBody(DashboardSummaryResponse.class).returnResult()
			.getResponseBody();
	}

	private static long countOf(List<CategoryResources> bars, String code) {
		return bars.stream().filter(bar -> bar.code().equals(code)).mapToLong(CategoryResources::resources).sum();
	}

	private RestTestClient.ResponseSpec summary(String token) {
		return summary(token, "");
	}

	private RestTestClient.ResponseSpec summary(String token, String query) {
		return client.get().uri(SUMMARY + query).header(AUTHORIZATION, "Bearer " + token).exchange();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private void insertEmployee(String code, long positionId, Long project, String status) {
		jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      project_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = :status), :project)""")
			.param("code", code)
			.param("position", positionId)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.update();
	}

}
