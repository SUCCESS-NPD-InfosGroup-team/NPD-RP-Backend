package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.planner.dto.request.AssignMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.AssignMembersRequest;
import com.npdinfosgroup.api.planner.dto.request.AssignmentDefaults;
import com.npdinfosgroup.api.planner.dto.request.MemberAssignment;
import com.npdinfosgroup.api.planner.dto.request.MemberRef;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersRequest;
import com.npdinfosgroup.api.planner.dto.response.AssignMembersResponse;
import com.npdinfosgroup.api.planner.dto.response.IdNameVersion;
import com.npdinfosgroup.api.planner.dto.response.MemberSummary;
import com.npdinfosgroup.api.planner.dto.response.RemoveMembersResponse;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The bulk assignment against a real database: Core QA (contract end 2027-03-31) is the target; Ana has no
 * project, Beto is on Comercial with a client contact, Lidia is an NPD lead and Pedro is on Baja. The service
 * commits, so each test cleans up.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProjectMembershipServiceTest {

	private static final String ACTOR = "operations-administrator.user";

	@Autowired
	private ProjectMembershipService service;

	@Autowired
	private JdbcClient jdbc;

	private long coreId;

	private long ana;

	private long beto;

	private long lidia;

	private long pedro;

	/** The projects and the people of the class comment. */
	@BeforeEach
	void createPeople() {
		long positionId = insert("INSERT INTO job_position (name) VALUES ('PM Analista') RETURNING id");
		long clientId = insert("INSERT INTO client (name) VALUES ('PM BANCO') RETURNING id");
		coreId = insert("INSERT INTO project (client_id, name, contract_end_date) VALUES (" + clientId
				+ ", 'PM Core QA', DATE '2027-03-31') RETURNING id");
		long comercialId = insert("INSERT INTO project (client_id, name) VALUES (" + clientId + ", 'PM Comercial') RETURNING id");
		lidia = insertEmployee("1", "Lidia Lead", positionId, "ACTIVO", null);
		jdbc.sql("UPDATE employee SET is_npd_lead = true WHERE id = :id").param("id", lidia).update();
		ana = insertEmployee("2", "Ana Abrego", positionId, "ACTIVO", null);
		beto = insertEmployee("3", "Beto Batista", positionId, "ACTIVO", comercialId);
		jdbc.sql("UPDATE employee SET client_contact_email = 'jefe@banco.com' WHERE id = :id").param("id", beto).update();
		pedro = insertEmployee("4", "Pedro Salida", positionId, "BAJA", null);
	}

	/** Leaves the database as the other tests expect it. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'PM%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'PM %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'PM %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'PM %'").update();
		jdbc.sql("DELETE FROM client_role WHERE name LIKE 'PM %'").update();
	}

	/** Ana is added with the contract end, Beto is moved with his own date and loses the client contact. */
	@Test
	void addsAndMovesPeople() {
		AssignMembersResponse response = assign(member(ana, 0),
				new MemberAssignment(beto, 0, null, null, null, LocalDate.of(2027, 6, 30), null));

		assertThat(List.of(response.project().name(), response.client().name())).containsExactly("PM Core QA", "PM BANCO");
		assertThat(List.of(response.assigned(), response.added(), response.moved())).containsExactly(2, 1, 1);
		assertThat(response.members()).extracting(MemberSummary::id, m -> m.previousProject() == null ? null : m.previousProject().name(),
				MemberSummary::endDate, MemberSummary::indefinite, MemberSummary::version)
			.containsExactly(tuple(ana, null, LocalDate.of(2027, 3, 31), false, 1),
					tuple(beto, "PM Comercial", LocalDate.of(2027, 6, 30), false, 1));
		// The audit compares the record before and after the write, as the database saved it
		assertThat(audit(beto)).contains(tuple("assignment.project", "PM Comercial", "PM Core QA"),
				tuple("assignment.leader", null, "Lidia Lead"), tuple("assignment.endDate", "Indefinido", "2027-06-30"),
				tuple("assignment.clientContactEmail", "jefe@banco.com", null));
		assertThat(audit(ana)).contains(tuple("assignment.project", null, "PM Core QA"),
				tuple("assignment.leader", null, "Lidia Lead"), tuple("assignment.endDate", null, "2027-03-31"));
	}

	/**
	 * Ana gets a role at the client, which is a role change written with the client and project as text; Beto
	 * keeps having none, so he gets nothing; and removing Ana from the project empties her role, which is
	 * not recorded (HU-04).
	 */
	@Test
	void writesTheRoleHistoryOfWhoseRoleChanged() {
		long roleId = insert("INSERT INTO client_role (name) VALUES ('PM Developer') RETURNING id");

		assign(new MemberAssignment(ana, 0, null, roleId, null, null, null), member(beto, 0));

		assertThat(roleEntries(beto)).isEmpty();
		assertThat(roleEntries(ana)).singleElement().satisfies(entry -> assertThat(entry).containsEntry("previous_role", null)
			.containsEntry("new_role", "PM Developer")
			.containsEntry("previous_level", 3)
			.containsEntry("new_level", 3)
			.containsEntry("client_name", "PM BANCO")
			.containsEntry("project_name", "PM Core QA")
			.containsEntry("created_by", ACTOR));

		remove(new MemberRef(ana, 1));

		assertThat(roleEntries(ana)).hasSize(1);
	}

	/** One wrong row stops the whole request: nobody is assigned and nothing is audited. */
	@Test
	void writesNothingWhenARowIsInvalid() {
		ValidationException error = catchThrowableOfType(ValidationException.class,
				() -> assign(member(ana, 0), member(pedro, 0)));

		assertThat(error.getProblems()).extracting(problem -> problem.details().get("employeeId"))
			.containsExactly(pedro);
		assertNothingWritten();
	}

	/** Someone saved Beto after the screen read him: 409 with who changed, and nothing is written. */
	@Test
	void rejectsAStaleVersion() {
		jdbc.sql("UPDATE employee SET version = 3 WHERE id = :id").param("id", beto).update();

		ApiException error = catchThrowableOfType(ApiException.class,
				() -> assign(member(ana, 0), member(beto, 0)));

		assertThat(error.getCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
		assertThat(error.getProperties().get("members")).asInstanceOf(InstanceOfAssertFactories.LIST)
			.singleElement()
			.asInstanceOf(InstanceOfAssertFactories.MAP)
			.containsEntry("employeeId", beto)
			.containsEntry("index", 1)
			.containsEntry("currentVersion", 3);
		assertNothingWritten();
	}

	/** An unknown project is not found; an inactive one cannot receive people. */
	@Test
	void requiresAnActiveProject() {
		assertThat(catchThrowableOfType(NotFoundException.class, () -> service.assign(
				new AssignMembersCommand(999_999_999, new AssignMembersRequest(null, List.of(member(ana, 0))), ACTOR)))).isNotNull();
		jdbc.sql("UPDATE project SET active = false WHERE id = :id").param("id", coreId).update();
		assertThat(catchThrowableOfType(ValidationException.class, () -> assign(member(ana, 0))).getProblems())
			.extracting(problem -> tuple(problem.field(), problem.code()))
			.containsExactly(tuple("projectId", FieldErrorCode.INACTIVE_PROJECT));
		assertNothingWritten();
	}

	/** Ana and Beto leave Core QA: project data cleared, laptop kept, and the change audited. */
	@Test
	void removesPeople() {
		putOnCore();

		RemoveMembersResponse response = remove(new MemberRef(ana, 0), new MemberRef(beto, 0));

		assertThat(response.removed()).isEqualTo(2);
		assertThat(response.members()).extracting(IdNameVersion::id, IdNameVersion::version)
			.containsExactly(tuple(ana, 1), tuple(beto, 1));
		assertThat(jdbc.sql("""
				SELECT count(*) FROM employee WHERE id IN (:ids) AND project_id IS NULL AND leader_id IS NULL
				  AND project_end_date IS NULL AND equipment_provider_id IS NOT NULL""")
			.param("ids", List.of(ana, beto))
			.query(Long.class)
			.single()).isEqualTo(2);
		assertThat(audit(ana)).contains(tuple("assignment.project", "PM Core QA", null),
				tuple("assignment.leader", "Lidia Lead", null));
	}

	/** Who is not in the project, repeated or unknown is reported on its row; a stale version is a 409. */
	@Test
	void removesNobodyWhenARowIsWrong() {
		putOnCore();

		ValidationException error = catchThrowableOfType(ValidationException.class, () -> remove(new MemberRef(ana, 0),
				new MemberRef(pedro, 0), new MemberRef(ana, 0), new MemberRef(999_999_999L, 0)));
		assertThat(error.getProblems()).extracting(problem -> tuple(problem.code(), problem.details().get("index")))
			.containsExactly(tuple(FieldErrorCode.NOT_IN_PROJECT, 1), tuple(FieldErrorCode.DUPLICATED, 2),
					tuple(FieldErrorCode.UNKNOWN_ID, 3));
		jdbc.sql("UPDATE employee SET version = 2 WHERE id = :id").param("id", beto).update();
		ApiException stale = catchThrowableOfType(ApiException.class,
				() -> remove(new MemberRef(ana, 0), new MemberRef(beto, 0)));
		assertThat(stale.getCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
		assertThat(jdbc.sql("SELECT count(*) FROM employee WHERE project_id = :core").param("core", coreId)
			.query(Long.class)
			.single()).isEqualTo(2);
	}

	/** Puts Ana and Beto on Core QA with Lidia as lead, an end date and a laptop. */
	private void putOnCore() {
		jdbc.sql("""
				UPDATE employee SET project_id = :core, leader_id = :lead, project_end_date = DATE '2027-06-30',
				       equipment_provider_id = (SELECT id FROM equipment_provider WHERE code = 'INFOS')
				WHERE id IN (:ids)""")
			.param("core", coreId)
			.param("lead", lidia)
			.param("ids", List.of(ana, beto))
			.update();
	}

	private RemoveMembersResponse remove(MemberRef... members) {
		return service.remove(new RemoveMembersCommand(coreId, new RemoveMembersRequest(List.of(members)), ACTOR));
	}

	/** Assigns to Core QA with Lidia as the shared lead. */
	private AssignMembersResponse assign(MemberAssignment... members) {
		AssignmentDefaults defaults = new AssignmentDefaults(lidia, null, null, null, null);
		return service.assign(new AssignMembersCommand(coreId, new AssignMembersRequest(defaults, List.of(members)), ACTOR));
	}

	private static MemberAssignment member(long id, int version) {
		return new MemberAssignment(id, version, null, null, null, null, null);
	}

	private void assertNothingWritten() {
		assertThat(jdbc.sql("SELECT count(*) FROM employee WHERE project_id = :core").param("core", coreId)
			.query(Long.class)
			.single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_type = 'employee'").query(Long.class).single())
			.isZero();
	}

	private List<java.util.Map<String, Object>> roleEntries(long id) {
		return jdbc.sql("""
				SELECT previous_role, new_role, previous_level, new_level, client_name, project_name, created_by
				FROM history_entry WHERE employee_id = :id AND type = 'ROLE_CHANGE' ORDER BY id""")
			.param("id", id)
			.query()
			.listOfRows();
	}

	private List<Tuple> audit(long id) {
		return jdbc.sql("SELECT field, old_value, new_value FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", id)
			.query((rs, row) -> tuple(rs.getString(1), rs.getString(2), rs.getString(3)))
			.list();
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, String name, long positionId, String status, Long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, on_probation,
				                      status_id, project_id)
				VALUES (:code, :name, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06', false,
				        (SELECT id FROM resource_status WHERE code = :status), :project)
				RETURNING id""")
			.param("code", "PM" + code)
			.param("name", name)
			.param("position", positionId)
			.param("status", status)
			.param("project", project, Types.BIGINT)
			.query(Long.class)
			.single();
	}

}
