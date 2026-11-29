package com.npdinfosgroup.api.planner.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.planner.dto.request.AssignMembersRequest;
import com.npdinfosgroup.api.planner.dto.request.AssignmentDefaults;
import com.npdinfosgroup.api.planner.dto.request.MemberAssignment;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.Project;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.validator.MemberAssignmentValidator.ResolvedMember;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * A bulk assignment without a database: who can be added or moved to a project, the lead, the catalogs, the
 * end date, and how each member's values are resolved from its own and the shared ones.
 */
@ExtendWith(MockitoExtension.class)
class MemberAssignmentValidatorTest {

	private static final short ACTIVE = 1;

	private static final short TERMINATED = 5;

	private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 30);

	private static final AssignmentDefaults LEAD_50 = new AssignmentDefaults(50L, null, null, null, null);

	@Mock
	private EmployeeRepository employees;

	@Mock
	private CatalogService catalogs;

	private MemberAssignmentValidator validator;

	private Project project;

	private List<Employee> people;

	/**
	 * Project 7 (contract end 2027-03-31), today 2026-12-01, and people: 1, 5 and 6 without project, 2 on
	 * project 12, 3 on Baja, 4 already in project 7, and 50, an NPD lead.
	 */
	@BeforeEach
	void setUp() {
		validator = new MemberAssignmentValidator(employees, catalogs,
				Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC));
		project = new Project();
		project.setId(7L);
		project.setContractEndDate(LocalDate.of(2027, 3, 31));
		people = new ArrayList<>(List.of(person(1, ACTIVE, null), person(2, ACTIVE, 12L), person(3, TERMINATED, null),
				person(4, ACTIVE, 7L), person(5, ACTIVE, null), person(6, ACTIVE, null), person(50, ACTIVE, null)));
		find(50).setNpdLead(true);
		lenient().when(employees.findAllById(anyCollection()))
			.thenAnswer(call -> people.stream().filter(p -> call.<Collection<Long>>getArgument(0).contains(p.getId())).toList());
		lenient().when(catalogs.findStatusId("BAJA")).thenReturn(Optional.of(TERMINATED));
		lenient().when(catalogs.findActive(any(), any())).thenReturn(Optional.of(true));
	}

	/** Own values win, the rest come from the defaults; the end date falls back to the contract end. */
	@Test
	void resolvesOwnAndSharedValues() {
		find(2).setEquipmentProviderId((short) 9);
		List<ResolvedMember> resolved = validator.validate(project, request(new AssignmentDefaults(50L, 8L, null, null, null),
				member(1, 3L, null, null), new MemberAssignment(2L, 0, null, null, null, LocalDate.of(2027, 6, 30), null),
				new MemberAssignment(5L, 4, null, null, (short) 1, null, true)));

		assertThat(resolved).extracting(m -> m.employee().getId(), ResolvedMember::version, ResolvedMember::leaderId,
				ResolvedMember::clientRoleId, ResolvedMember::equipmentId, ResolvedMember::endDate, ResolvedMember::indefinite)
			.containsExactly(tuple(1L, 2, 50L, 3L, null, LocalDate.of(2027, 3, 31), false),
					tuple(2L, 0, 50L, 8L, (short) 9, LocalDate.of(2027, 6, 30), false),
					tuple(5L, 4, 50L, 8L, (short) 1, null, true));
	}

	/** An empty list and a list over 100 people are rejected before reading anyone. */
	@Test
	void rejectsAnEmptyOrTooLongList() {
		assertThat(problems(new AssignMembersRequest(null, null)))
			.containsExactly(tuple("members", FieldErrorCode.REQUIRED, Map.of()));
		assertThat(problems(new AssignMembersRequest(null, Collections.nCopies(101, member(1, null, null, null)))))
			.containsExactly(tuple("members", FieldErrorCode.TOO_MANY, Map.of()));
		verifyNoInteractions(employees);
	}

	/** Each person that cannot be assigned is reported on its row, with its id and position. */
	@Test
	void reportsThePeopleWhoCannotBeAssigned() {
		assertThat(problems(request(LEAD_50, new MemberAssignment(null, 0, null, null, null, null, null),
				member(99, null, null, null), member(3, null, null, null), member(4, null, null, null),
				member(1, null, null, null), member(1, null, null, null),
				new MemberAssignment(2L, null, null, null, null, null, null))))
			.containsExactly(tuple("employeeId", FieldErrorCode.REQUIRED, Map.of("index", 0)),
					tuple("employeeId", FieldErrorCode.UNKNOWN_ID, Map.of("employeeId", 99L, "index", 1)),
					tuple("employeeId", FieldErrorCode.TERMINATED, Map.of("employeeId", 3L, "index", 2)),
					tuple("employeeId", FieldErrorCode.ALREADY_IN_PROJECT, Map.of("employeeId", 4L, "index", 3)),
					tuple("employeeId", FieldErrorCode.DUPLICATED, Map.of("employeeId", 1L, "index", 5)),
					tuple("version", FieldErrorCode.REQUIRED, Map.of("employeeId", 2L, "index", 6)));
	}

	/** Lead rules: a shared problem once on the defaults, an own or self lead on the row; the current lead stays. */
	@Test
	void checksTheLead() {
		people.add(person(60, TERMINATED, null));
		people.add(person(61, ACTIVE, null));
		find(2).setLeaderId(61L);
		assertThat(problems(request(new AssignmentDefaults(61L, null, null, null, null), member(1, null, null, null),
				member(2, null, null, null), member(5, null, 60L, null), member(6, null, 6L, null),
				member(50, null, 77L, null))))
			.containsExactly(tuple("defaults.leaderId", FieldErrorCode.NOT_NPD_LEADER, Map.of()),
					tuple("leaderId", FieldErrorCode.INACTIVE_LEADER, Map.of("employeeId", 5L, "index", 2)),
					tuple("leaderId", FieldErrorCode.SELF_LEADER, Map.of("employeeId", 6L, "index", 3)),
					tuple("leaderId", FieldErrorCode.UNKNOWN_ID, Map.of("employeeId", 50L, "index", 4)));
		assertThat(problems(request(null, member(1, null, null, null), member(2, null, null, null))))
			.containsExactly(tuple("defaults.leaderId", FieldErrorCode.REQUIRED, Map.of()));
	}

	/** Catalog values: an own value on the row, a shared one once on the defaults. */
	@Test
	void checksTheCatalogs() {
		when(catalogs.findActive(Catalog.CLIENT_ROLES, 3L)).thenReturn(Optional.empty());
		when(catalogs.findActive(Catalog.EQUIPMENT, (short) 2)).thenReturn(Optional.of(false));
		assertThat(problems(request(new AssignmentDefaults(50L, null, (short) 2, null, null), member(1, 3L, null, null),
				member(2, null, null, null))))
			.containsExactly(tuple("defaults.equipmentId", FieldErrorCode.NOT_SPECIFIED_VALUE, Map.of()),
					tuple("clientRoleId", FieldErrorCode.UNKNOWN_ID, Map.of("employeeId", 1L, "index", 0)));
	}

	/** End date: date and "indefinido" together, a passed date, or no date at all. */
	@Test
	void checksTheEndDate() {
		assertThat(problems(request(new AssignmentDefaults(50L, null, null, YESTERDAY, true),
				new MemberAssignment(1L, 0, null, null, null, LocalDate.of(2027, 1, 1), true),
				new MemberAssignment(2L, 0, null, null, null, YESTERDAY, false), member(5, null, null, null))))
			.containsExactly(tuple("defaults.endDate", FieldErrorCode.CONFLICTING_VALUES, Map.of()),
					tuple("endDate", FieldErrorCode.CONFLICTING_VALUES, Map.of("employeeId", 1L, "index", 0)),
					tuple("endDate", FieldErrorCode.DATE_IN_PAST, Map.of("employeeId", 2L, "index", 1)));
		project.setContractEndDate(null);
		assertThat(problems(request(new AssignmentDefaults(50L, null, null, YESTERDAY, null), member(1, null, null, null),
				new MemberAssignment(2L, 0, null, null, null, null, false))))
			.containsExactly(tuple("defaults.endDate", FieldErrorCode.DATE_IN_PAST, Map.of()));
		assertThat(problems(request(LEAD_50, member(1, null, null, null))))
			.containsExactly(tuple("endDate", FieldErrorCode.REQUIRED, Map.of("employeeId", 1L, "index", 0)));
	}

	private List<Tuple> problems(AssignMembersRequest request) {
		ValidationException error = catchThrowableOfType(ValidationException.class,
				() -> validator.validate(project, request));
		assertThat(error).isNotNull();
		assertThat(error.getScope()).isEqualTo("members");
		return error.getProblems().stream().map(problem -> tuple(problem.field(), problem.code(), problem.details())).toList();
	}

	private Employee find(long id) {
		return people.stream().filter(p -> p.getId() == id).findFirst().orElseThrow();
	}

	private static AssignMembersRequest request(AssignmentDefaults defaults, MemberAssignment... members) {
		return new AssignMembersRequest(defaults, List.of(members));
	}

	private static MemberAssignment member(long id, Long clientRoleId, Long leaderId, Short equipmentId) {
		return new MemberAssignment(id, (int) id + 1, leaderId, clientRoleId, equipmentId, null, null);
	}

	private static Employee person(long id, short status, Long projectId) {
		Employee employee = new Employee();
		employee.setId(id);
		employee.setStatusId(status);
		employee.setProjectId(projectId);
		return employee;
	}

}
