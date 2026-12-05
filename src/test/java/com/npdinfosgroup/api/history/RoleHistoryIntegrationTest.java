package com.npdinfosgroup.api.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The automatic role-change entries (HU-04), end to end through the resource endpoints: when an entry is
 * written, what it says, and that it is saved together with the change (CA-01 to CA-07).
 * <p>
 * The requests run in the server's own transactions, so each test cleans up the rows it created.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class RoleHistoryIntegrationTest {

	private static final String ADMIN = "operations-administrator";

	private static final String RESOURCES = "/api/v1/planner/resources";

	private static final LocalDate HIRE_DATE = LocalDate.of(2024, 3, 11);

	private static final LocalDate END_DATE = LocalDate.now(ZoneId.of("America/Bogota")).plusMonths(3);

	@Autowired
	private RestTestClient client;

	@Autowired
	private JdbcClient jdbc;

	@MockitoSpyBean
	private HistoryEntryRepository historyEntries;

	private long positionId;

	private long juniorRoleId;

	private long developerRoleId;

	private long projectId;

	private short genderId;

	private short workModeId;

	private short equipmentId;

	private long leaderId;

	/** A client with a project, two roles at the client and the catalogs a resource needs. */
	@BeforeEach
	void createFixture() {
		positionId = insert("INSERT INTO job_position (name) VALUES ('RH Analista') RETURNING id");
		juniorRoleId = insert("INSERT INTO client_role (name) VALUES ('RH Junior Developer') RETURNING id");
		developerRoleId = insert("INSERT INTO client_role (name) VALUES ('RH Developer') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('RH Banesco') RETURNING id");
		projectId = jdbc.sql("INSERT INTO project (client_id, name) VALUES (:client, 'RH Core') RETURNING id")
			.param("client", clientId)
			.query(Long.class)
			.single();
		genderId = catalogId("gender", "F");
		workModeId = catalogId("work_modality", "VIRTUAL");
		equipmentId = catalogId("equipment_provider", "CLIENTE");
		leaderId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id,
				                      work_modality_id, is_npd_lead)
				VALUES ('RH-L1', 'Lorena Batista', :gender, :position, 3, DATE '2020-01-06',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :workModality, true)
				RETURNING id""")
			.param("gender", genderId)
			.param("position", positionId)
			.param("workModality", workModeId)
			.query(Long.class)
			.single();
	}

	/** Leaves the database as the other tests expect it; the entries go with their employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log").update();
		jdbc.sql("UPDATE employee SET leader_id = NULL").update();
		jdbc.sql("DELETE FROM employee").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'RH %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'RH %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'RH %'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'RH %'").update();
	}

	/** CA-07: registering a person writes their initial role, dated on the hire date, by who registered. */
	@Test
	void registeringWritesTheInitialRole() {
		long id = register();

		assertThat(entries(id)).singleElement().satisfies(entry -> {
			assertThat(entry).containsEntry("initial_role", true)
				.containsEntry("new_role", "RH Junior Developer")
				.containsEntry("new_level", 2)
				.containsEntry("client_name", "RH Banesco")
				.containsEntry("project_name", "RH Core")
				.containsEntry("created_by", TestSecurityConfiguration.usernameOf(ADMIN));
			assertThat(entry.get("previous_role")).isNull();
			assertThat(entry.get("event_date").toString()).isEqualTo(HIRE_DATE.toString());
		});
	}

	/** CA-06 and CA-01, CA-02: a new level, then a new role, each add one entry with the text of where. */
	@Test
	void editingTheLevelAndTheRoleWritesEntries() {
		long id = register();

		put(id, current(id, 3, juniorRoleId, END_DATE)).expectStatus().isOk();
		put(id, current(id, 3, developerRoleId, END_DATE)).expectStatus().isOk();

		List<Map<String, Object>> entries = entries(id);
		assertThat(entries).hasSize(3);
		assertThat(entries.get(1)).containsEntry("initial_role", false)
			.containsEntry("previous_level", 2)
			.containsEntry("new_level", 3)
			.containsEntry("previous_role", "RH Junior Developer")
			.containsEntry("new_role", "RH Junior Developer");
		assertThat(entries.get(2)).containsEntry("previous_role", "RH Junior Developer")
			.containsEntry("new_role", "RH Developer")
			.containsEntry("previous_level", 3)
			.containsEntry("new_level", 3)
			.containsEntry("client_name", "RH Banesco")
			.containsEntry("project_name", "RH Core")
			.containsEntry("created_by", TestSecurityConfiguration.usernameOf(ADMIN));
		assertThat(entries.get(2).get("event_date").toString()).isEqualTo(LocalDate.now(ZoneId.of("America/Bogota")).toString());
	}

	/** CA-03: another field of the record changes, and no entry is written. */
	@Test
	void editingAnotherFieldWritesNothing() {
		long id = register();

		put(id, current(id, 2, juniorRoleId, END_DATE.plusMonths(1))).expectStatus().isOk();

		assertThat(entries(id)).hasSize(1);
	}

	/** A corrected hire date moves the initial role with it. */
	@Test
	void correctingTheHireDateMovesTheInitialRole() {
		long id = register();
		Map<String, Object> request = current(id, 2, juniorRoleId, END_DATE);
		request.put("hireDate", HIRE_DATE.plusDays(7).toString());

		put(id, request).expectStatus().isOk();

		assertThat(entries(id)).singleElement()
			.satisfies(entry -> assertThat(entry.get("event_date").toString()).isEqualTo(HIRE_DATE.plusDays(7).toString()));
	}

	/** CA-05: if the entry cannot be written, the change is not saved either and the user gets the error. */
	@Test
	void doesNotSaveTheChangeWhenTheEntryFails() {
		long id = register();
		doThrow(new IllegalStateException("history is down")).when(historyEntries).saveAndFlush(any());

		put(id, current(id, 4, juniorRoleId, END_DATE)).expectStatus()
			.is5xxServerError()
			.expectBody()
			.jsonPath("$.code").isEqualTo("INTERNAL_ERROR");

		assertThat(jdbc.sql("SELECT level FROM employee WHERE id = :id").param("id", id).query(Integer.class).single())
			.isEqualTo(2);
		assertThat(versionOf(id)).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id AND action = 'UPDATE'")
			.param("id", id)
			.query(Long.class)
			.single()).isZero();
	}

	private long register() {
		Map<String, Object> request = new HashMap<>(current(null, 2, juniorRoleId, END_DATE));
		request.put("employeeNumber", "RH-1");
		request.put("name", "Ana Torres");
		request.remove("version");
		client.post()
			.uri(RESOURCES)
			.header(AUTHORIZATION, "Bearer " + ADMIN)
			.contentType(APPLICATION_JSON)
			.body(request)
			.exchange()
			.expectStatus()
			.isCreated();
		return jdbc.sql("SELECT id FROM employee WHERE code = 'RH-1'").query(Long.class).single();
	}

	/** The form of Ana Torres on the project with the level and role given. */
	private Map<String, Object> current(Long id, int level, long roleId, LocalDate endDate) {
		Map<String, Object> request = new HashMap<>();
		request.put("employeeNumber", "RH-1");
		request.put("name", "Ana Torres");
		request.put("positionId", positionId);
		request.put("level", level);
		request.put("workModeId", workModeId);
		request.put("genderId", genderId);
		request.put("hireDate", HIRE_DATE.toString());
		request.put("onProbation", false);
		request.put("status", "ACTIVO");
		if (id != null) {
			request.put("version", versionOf(id));
		}
		Map<String, Object> assignment = new HashMap<>();
		assignment.put("projectId", projectId);
		assignment.put("leaderId", leaderId);
		assignment.put("clientRoleId", roleId);
		assignment.put("equipmentId", equipmentId);
		assignment.put("endDate", endDate.toString());
		assignment.put("indefinite", false);
		request.put("assignment", assignment);
		return request;
	}

	private RestTestClient.ResponseSpec put(long id, Object body) {
		return client.put()
			.uri(RESOURCES + "/" + id)
			.header(AUTHORIZATION, "Bearer " + ADMIN)
			.contentType(APPLICATION_JSON)
			.body(body)
			.exchange();
	}

	private List<Map<String, Object>> entries(long employeeId) {
		return jdbc.sql("""
				SELECT initial_role, previous_role, new_role, previous_level, new_level, client_name, project_name,
				       event_date, created_by
				FROM history_entry WHERE employee_id = :id AND type = 'ROLE_CHANGE' ORDER BY id""")
			.param("id", employeeId)
			.query()
			.listOfRows();
	}

	private int versionOf(long id) {
		return jdbc.sql("SELECT version FROM employee WHERE id = :id").param("id", id).query(Integer.class).single();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private short catalogId(String table, String code) {
		return jdbc.sql("SELECT id FROM " + table + " WHERE code = :code").param("code", code).query(Short.class).single();
	}

}
