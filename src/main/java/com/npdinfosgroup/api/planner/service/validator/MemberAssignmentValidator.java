package com.npdinfosgroup.api.planner.service.validator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.npdinfosgroup.api.planner.dto.request.AssignMembersRequest;
import com.npdinfosgroup.api.planner.dto.request.AssignmentDefaults;
import com.npdinfosgroup.api.planner.dto.request.MemberAssignment;
import com.npdinfosgroup.api.planner.dto.request.MemberRef;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersRequest;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.Project;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Component;

/**
 * Checks a bulk assignment (SCRUM-127, HU-08) with the rules of "Editar recurso" before anything is written,
 * and resolves each member's values: its own value, else the shared default.
 * <p>
 * Every problem is collected, so the screen marks all the wrong rows at once. A row problem carries the
 * person ({@code employeeId}) and its position in {@code members} ({@code index}); a problem of a shared
 * value is reported once, on {@code defaults.<field>}. It also checks who a bulk removal takes out of a project.
 */
@Component
public class MemberAssignmentValidator {

	/** The texts of the problems are {@code validation.members.<field>.<CODE>}. */
	public static final String MESSAGE_SCOPE = "members";

	/** Most people in one request. */
	public static final int MAX_MEMBERS = 100;

	private static final String DEFAULTS = "defaults.";

	private static final String LEADER = "leaderId";

	private static final String END_DATE = "endDate";

	private static final String INDEX = "index";

	private final EmployeeRepository employees;

	private final CatalogService catalogs;

	private final Clock clock;

	/**
	 * The values to write for one member, once validated.
	 *
	 * @param employee the person
	 * @param version the version the screen showed, compared with the current one by the service
	 * @param leaderId NPD lead
	 * @param clientRoleId role in the client; {@code null} = none
	 * @param equipmentId laptop; the current one when neither the member nor the defaults set it
	 * @param endDate end date in the project; {@code null} when indefinite
	 * @param indefinite without end date
	 */
	public record ResolvedMember(Employee employee, int version, long leaderId, Long clientRoleId, Short equipmentId,
			LocalDate endDate, boolean indefinite) {
	}

	/**
	 * Creates the validator.
	 *
	 * @param employees reads the members and the leads in one query
	 * @param catalogs catalog checks and the id of Baja
	 * @param clock gives today for the "already passed" rule
	 */
	MemberAssignmentValidator(EmployeeRepository employees, CatalogService catalogs, Clock clock) {
		this.employees = employees;
		this.catalogs = catalogs;
		this.clock = clock;
	}

	/**
	 * Validates a bulk assignment and resolves each member's values.
	 *
	 * @param project the target project, already found and active
	 * @param request the request
	 * @return one resolved member per member of the request, in the same order
	 * @throws ValidationException with every problem, when there is at least one
	 */
	public List<ResolvedMember> validate(Project project, AssignMembersRequest request) {
		List<MemberAssignment> members = checkSize(request.members());
		AssignmentDefaults defaults = Objects.requireNonNullElse(request.defaults(),
				new AssignmentDefaults(null, null, null, null, null));
		Check check = new Check(project, defaults, load(members, defaults),
				catalogs.findStatusId(ResourceRequestValidator.TERMINATED).orElseThrow());
		if (defaults.endDate() != null && Boolean.TRUE.equals(defaults.indefinite())) {
			check.problems.add(FieldProblem.of(DEFAULTS + END_DATE, FieldErrorCode.CONFLICTING_VALUES));
		}
		List<ResolvedMember> resolved = new ArrayList<>();
		for (int index = 0; index < members.size(); index++) {
			check.member(members.get(index), index).ifPresent(resolved::add);
		}
		if (!check.problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, check.problems.stream()
				.sorted(Comparator.comparingInt(problem -> (int) problem.details().getOrDefault(INDEX, -1)))
				.toList());
		}
		return resolved;
	}

	/**
	 * Validates who a bulk removal takes out of a project: each person must be in it, and only once.
	 *
	 * @param project the project, already found
	 * @param request the people, each with the version the screen showed
	 * @return the person of each member of the request, in the same order
	 * @throws ValidationException with every problem, when there is at least one
	 */
	public List<Employee> validateRemoval(Project project, RemoveMembersRequest request) {
		List<MemberRef> members = checkSize(request.members());
		Map<Long, Employee> people = employees
			.findAllById(members.stream().map(MemberRef::employeeId).filter(Objects::nonNull).collect(Collectors.toSet()))
			.stream()
			.collect(Collectors.toMap(Employee::getId, Function.identity()));
		List<FieldProblem> problems = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		List<Employee> found = new ArrayList<>();
		for (int index = 0; index < members.size(); index++) {
			Long id = members.get(index).employeeId();
			Map<String, Object> row = id == null ? Map.of(INDEX, index) : Map.of("employeeId", id, INDEX, index);
			Employee employee = id == null ? null : people.get(id);
			FieldErrorCode code = id == null ? FieldErrorCode.REQUIRED
					: !seen.add(id) ? FieldErrorCode.DUPLICATED
					: employee == null ? FieldErrorCode.UNKNOWN_ID
					: !project.getId().equals(employee.getProjectId()) ? FieldErrorCode.NOT_IN_PROJECT : null;
			if (code != null) {
				problems.add(new FieldProblem("employeeId", code, List.of(), row));
			}
			else if (members.get(index).version() == null) {
				problems.add(new FieldProblem("version", FieldErrorCode.REQUIRED, List.of(), row));
			}
			else {
				found.add(employee);
			}
		}
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, problems);
		}
		return found;
	}

	/** The members of a request: from 1 to {@link #MAX_MEMBERS}, else the request is rejected at once. */
	private static <T> List<T> checkSize(List<T> requested) {
		List<T> members = Objects.requireNonNullElse(requested, List.of());
		if (members.isEmpty() || members.size() > MAX_MEMBERS) {
			throw new ValidationException(MESSAGE_SCOPE, List.of(FieldProblem.of("members",
					members.isEmpty() ? FieldErrorCode.REQUIRED : FieldErrorCode.TOO_MANY)));
		}
		return members;
	}

	/** The members and every lead named in the request, by id, in one query. */
	private Map<Long, Employee> load(List<MemberAssignment> members, AssignmentDefaults defaults) {
		Set<Long> ids = Stream.concat(Stream.of(defaults.leaderId()),
				members.stream().flatMap(member -> Stream.of(member.employeeId(), member.leaderId())))
			.filter(Objects::nonNull)
			.collect(Collectors.toSet());
		return employees.findAllById(ids).stream().collect(Collectors.toMap(Employee::getId, Function.identity()));
	}

	/** The checks of one request: what it shares, and the problems found so far. */
	private final class Check {

		private final Project project;

		private final AssignmentDefaults defaults;

		private final Map<Long, Employee> people;

		private final short terminated;

		private final Set<FieldProblem> problems = new LinkedHashSet<>();

		private final Set<Long> seen = new HashSet<>();

		private final Map<String, Optional<Boolean>> catalogValues = new HashMap<>();

		/** Whether the member being checked has a problem, even one already reported for another member. */
		private boolean failed;

		private Check(Project project, AssignmentDefaults defaults, Map<Long, Employee> people, short terminated) {
			this.project = project;
			this.defaults = defaults;
			this.people = people;
			this.terminated = terminated;
		}

		/** Checks one member; its resolved values when the row itself has no problem. */
		private Optional<ResolvedMember> member(MemberAssignment member, int index) {
			Long id = member.employeeId();
			Map<String, Object> row = id == null ? Map.of(INDEX, index) : Map.of("employeeId", id, INDEX, index);
			failed = false;
			Employee employee = id == null ? null : people.get(id);
			FieldErrorCode personProblem = id == null ? FieldErrorCode.REQUIRED
					: !seen.add(id) ? FieldErrorCode.DUPLICATED
					: employee == null ? FieldErrorCode.UNKNOWN_ID
					: employee.getStatusId() == terminated ? FieldErrorCode.TERMINATED
					: project.getId().equals(employee.getProjectId()) ? FieldErrorCode.ALREADY_IN_PROJECT : null;
			if (personProblem != null) {
				add("employeeId", personProblem, row);
				return Optional.empty();
			}
			if (member.version() == null) {
				add("version", FieldErrorCode.REQUIRED, row);
			}
			Long leaderId = leader(member, employee, row);
			Long roleId = catalog(member.clientRoleId(), defaults.clientRoleId(), "clientRoleId", Catalog.CLIENT_ROLES, row);
			Short equipmentId = catalog(member.equipmentId(), defaults.equipmentId(), "equipmentId", Catalog.EQUIPMENT, row);
			// The member's own choice (a date or "indefinido") wins over the defaults
			boolean indefinite = member.indefinite() != null ? member.indefinite()
					: member.endDate() == null && Boolean.TRUE.equals(defaults.indefinite());
			if (member.endDate() != null && Boolean.TRUE.equals(member.indefinite())) {
				add(END_DATE, FieldErrorCode.CONFLICTING_VALUES, row);
			}
			LocalDate endDate = indefinite ? null : endDate(member, row);
			if (failed) {
				return Optional.empty();
			}
			return Optional.of(new ResolvedMember(employee, member.version(), leaderId, roleId,
					equipmentId != null ? equipmentId : employee.getEquipmentProviderId(), endDate, indefinite));
		}

		/** The member's lead, with the rules of "Editar recurso"; a new lead must be an NPD lead (SCRUM-241). */
		private Long leader(MemberAssignment member, Employee employee, Map<String, Object> row) {
			boolean own = member.leaderId() != null;
			Long leaderId = own ? member.leaderId() : defaults.leaderId();
			if (leaderId == null) {
				add(DEFAULTS + LEADER, FieldErrorCode.REQUIRED, Map.of());
				return null;
			}
			Employee leader = people.get(leaderId);
			FieldErrorCode code = leader == null ? FieldErrorCode.UNKNOWN_ID
					: leader.getStatusId() == terminated ? FieldErrorCode.INACTIVE_LEADER
					: leaderId.equals(employee.getId()) ? FieldErrorCode.SELF_LEADER
					: !leaderId.equals(employee.getLeaderId()) && !leader.isNpdLead() ? FieldErrorCode.NOT_NPD_LEADER : null;
			if (code == FieldErrorCode.SELF_LEADER || own) {
				addIf(code, LEADER, row);
			}
			else {
				addIf(code, DEFAULTS + LEADER, Map.of());
			}
			return leaderId;
		}

		/** The member's value of a catalog field, else the default; an unknown or "No especificado" value fails. */
		private <T extends Number> T catalog(T own, T shared, String field, Catalog catalog, Map<String, Object> row) {
			T id = own != null ? own : shared;
			if (id == null) {
				return null;
			}
			Optional<Boolean> active = catalogValues.computeIfAbsent(catalog + ":" + id, key -> catalogs.findActive(catalog, id));
			FieldErrorCode code = active.isEmpty() ? FieldErrorCode.UNKNOWN_ID
					: Boolean.FALSE.equals(active.get()) ? FieldErrorCode.NOT_SPECIFIED_VALUE : null;
			if (own != null) {
				addIf(code, field, row);
			}
			else {
				addIf(code, DEFAULTS + field, Map.of());
			}
			return id;
		}

		/** The member's end date, else the default one, else the project's contract end (P-13). */
		private LocalDate endDate(MemberAssignment member, Map<String, Object> row) {
			LocalDate date = Stream.of(member.endDate(), defaults.endDate(), project.getContractEndDate())
				.filter(Objects::nonNull)
				.findFirst()
				.orElse(null);
			if (date == null) {
				add(END_DATE, FieldErrorCode.REQUIRED, row);
			}
			else if (date.isBefore(LocalDate.now(clock))) {
				boolean shared = member.endDate() == null && defaults.endDate() != null;
				add(shared ? DEFAULTS + END_DATE : END_DATE, FieldErrorCode.DATE_IN_PAST, shared ? Map.of() : row);
			}
			return date;
		}

		private void addIf(FieldErrorCode code, String field, Map<String, Object> details) {
			if (code != null) {
				add(field, code, details);
			}
		}

		private void add(String field, FieldErrorCode code, Map<String, Object> details) {
			failed = true;
			problems.add(new FieldProblem(field, code, List.of(), details));
		}

	}

}
