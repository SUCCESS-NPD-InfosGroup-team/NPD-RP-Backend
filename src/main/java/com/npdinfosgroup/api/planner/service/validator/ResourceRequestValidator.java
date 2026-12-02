package com.npdinfosgroup.api.planner.service.validator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.planner.dto.request.AssignmentRequest;
import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceRequest;
import com.npdinfosgroup.api.planner.dto.request.ResourceForm;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.TerminationRequest;
import com.npdinfosgroup.api.planner.dto.request.UpdateResourceRequest;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.Project;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ProjectRepository;
import com.npdinfosgroup.api.planner.persistence.entity.TerminationReason;
import com.npdinfosgroup.api.planner.persistence.repository.TerminationReasonRepository;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

/**
 * Checks a resource before it is saved and reports every problem at once, so the form can list them
 * all in its error summary instead of one per attempt.
 * <p>
 * Combines the Jakarta constraints of the request with the rules that depend on other fields or on
 * the database: the project fields only when there is a project, the termination only on Baja, dates,
 * inactive "No especificado" values and duplicates. Registration and edit share the rules; on an edit
 * the record being edited does not count as a duplicate of itself.
 */
@Component
public class ResourceRequestValidator {

	/** Status that ends the employment: requires a termination and leaves the project. */
	public static final String TERMINATED = "BAJA";

	/** Termination reason of a lead whose user left the NPD lead role (V12; not offered in Recursos). */
	public static final String ROLE_CHANGE = "CAMBIO_DE_ROL";

	/** Fields in form order, so the error summary reads top to bottom. */
	private static final List<String> FORM_ORDER = List.of("employeeNumber", "name", "email", "jobTitleId",
			"positionId", "level", "businessUnitId", "workModeId", "genderId", "talentReviewId", "hireDate", "onProbation", "status", "npdLead",
			"termination.date", "termination.reasonId", "assignment.projectId", "assignment.leaderId",
			"assignment.clientRoleId", "assignment.equipmentId", "assignment.endDate", "assignment.clientContactEmail",
			"endDate", "version");

	/** Scope of the field messages of this form ({@code validation.resource.<field>.<CODE>}). */
	public static final String MESSAGE_SCOPE = "resource";

	private static final String EMPLOYEE_NUMBER = "employeeNumber";

	private static final String ASSIGNMENT_END_DATE = "assignment.endDate";

	private static final String ASSIGNMENT_LEADER = "assignment.leaderId";

	private final Validator validator;

	private final CatalogService catalogs;

	private final ProjectRepository projects;

	private final EmployeeRepository employees;

	private final Clock clock;

	private final TerminationReasonRepository reasons;

	/**
	 * Creates the validator.
	 *
	 * @param validator Jakarta Bean Validation
	 * @param catalogs catalog and status checks
	 * @param projects project checks
	 * @param employees lead and duplicate checks
	 * @param clock gives today for the "already passed" rule
	 * @param reasons gives the id of the "Cambio de rol" reason
	 */
	ResourceRequestValidator(Validator validator, CatalogService catalogs, ProjectRepository projects,
			EmployeeRepository employees, Clock clock, TerminationReasonRepository reasons) {
		this.validator = validator;
		this.catalogs = catalogs;
		this.projects = projects;
		this.employees = employees;
		this.clock = clock;
		this.reasons = reasons;
	}

	/**
	 * Validates a new resource.
	 *
	 * @param request the resource to register
	 * @return the id of its employment status
	 * @throws ValidationException with every invalid field, when there is at least one
	 * @throws ApiException {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} when the only problem is that the
	 *         employee number is already registered
	 */
	public short validateNew(RegisterResourceRequest request) {
		return validate(request, null, null, new ArrayList<>());
	}

	/**
	 * Validates the edit of a resource. The same rules as a registration apply, so imported values
	 * that can no longer be chosen ("No especificado", an inactive project, a lead on Baja, an end
	 * date that already passed, a lead that is no longer an NPD lead) must be corrected before the
	 * record can be saved (SCRUM-242 HU-02 CA-11). Marking the record as NPD lead is not allowed on Baja.
	 * <p>
	 * A Baja by "Cambio de rol" (SCRUM-53 design §7) keeps its inactive reason, but cannot go back to
	 * Activo or Licencia here: it comes back only by changing its user's role to NPD lead in Usuarios.
	 *
	 * @param id id of the resource being edited
	 * @param request the resource as it should be saved
	 * @param currentReasonId the termination reason saved today, or {@code null} if it has none
	 * @param currentNpdLead whether the record is marked as NPD lead today
	 * @return the id of its employment status
	 * @throws ValidationException with every invalid field, when there is at least one
	 * @throws ApiException {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} when the only problem is that
	 *         another resource has the employee number
	 */
	public short validateUpdate(long id, UpdateResourceRequest request, Short currentReasonId, boolean currentNpdLead) {
		List<FieldProblem> problems = new ArrayList<>();
		// A lead already marked who goes to Baja keeps the mark (SCRUM-241 CA-07); only marking is refused
		if (Boolean.TRUE.equals(request.npdLead()) && !currentNpdLead && isTerminated(request)) {
			problems.add(FieldProblem.of("npdLead", FieldErrorCode.TERMINATED_NPD_LEAD));
		}
		return validate(request, id, currentReasonId, problems);
	}

	/**
	 * Validates a departure registered from the resource detail, with the termination rules of an edit
	 * to Baja: date and reason required, the date not before the hire date and an active reason. The
	 * reason "Cambio de rol" is never accepted here, since only a user's role change gives it.
	 *
	 * @param command the version that was read, the termination date and reason
	 * @param hireDate the resource's hire date, or {@code null} if it has none
	 * @return the id of the Baja status
	 * @throws ValidationException with every invalid field, when there is at least one
	 */
	public short validateTermination(TerminateResourceCommand command, LocalDate hireDate) {
		List<FieldProblem> problems = new ArrayList<>();
		// Without the version the service cannot tell whether someone saved the record after it was read
		if (command.version() == null) {
			problems.add(FieldProblem.of("version", FieldErrorCode.REQUIRED));
		}
		checkTermination(new TerminationRequest(command.terminationDate(), command.reasonId()), hireDate, false,
				problems);
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, inFormOrder(problems));
		}
		return catalogs.findStatusId(TERMINATED).orElseThrow();
	}

	/**
	 * Validates the new end date of a resource Pendiente de confirmación, with the end date rule of the
	 * edit form: a date not before today or "Indefinido", one of the two.
	 *
	 * @param command the version that was read and the new end date or "Indefinido"
	 * @throws ValidationException with every invalid field, when there is at least one
	 */
	public void validateExtension(ExtendEndDateCommand command) {
		List<FieldProblem> problems = new ArrayList<>();
		if (command.version() == null) {
			problems.add(FieldProblem.of("version", FieldErrorCode.REQUIRED));
		}
		checkEndDate("endDate", command.endDate(), command.indefinite(), problems);
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, inFormOrder(problems));
		}
	}

	/**
	 * Collects every problem of a resource and throws them together.
	 *
	 * @param request the resource
	 * @param id id of the edited resource, or {@code null} for a new one
	 * @param currentReasonId termination reason saved today, or {@code null} for a new resource or one without
	 * @param problems problems already found by the caller, reported with the others
	 * @return the id of its employment status
	 */
	private short validate(ResourceForm request, Long id, Short currentReasonId, List<FieldProblem> problems) {
		problems.addAll(ConstraintProblems.of(validator.validate(request), ""));
		Optional<Short> statusId = checkStatus(request.status(), problems);
		checkCatalog(problems, "jobTitleId", Catalog.JOB_TITLES, request.jobTitleId());
		checkCatalog(problems, "positionId", Catalog.POSITIONS, request.positionId());
		checkCatalog(problems, "businessUnitId", Catalog.BUSINESS_UNITS, request.businessUnitId());
		checkCatalog(problems, "workModeId", Catalog.WORK_MODES, request.workModeId());
		checkCatalog(problems, "genderId", Catalog.GENDERS, request.genderId());
		checkCatalog(problems, "talentReviewId", Catalog.TALENT_REVIEWS, request.talentReviewId());
		boolean leftByRoleChange = currentReasonId != null && currentReasonId.equals(roleChangeReasonId());
		if (isTerminated(request)) {
			checkTermination(request.termination(), request.hireDate(), leftByRoleChange, problems);
		}
		else if (leftByRoleChange && statusId.isPresent()) {
			problems.add(FieldProblem.of("status", FieldErrorCode.ROLE_CHANGE_TERMINATION));
		}
		else if (request.assignment() != null) {
			checkAssignment(request.assignment(), id, problems);
		}
		checkEmailFree(request.email(), id, problems);

		Optional<Employee> existing = hasProblem(problems, EMPLOYEE_NUMBER) ? Optional.empty()
				: findOtherWithNumber(request.employeeNumber().strip(), id);
		if (existing.isPresent() && problems.isEmpty()) {
			throw employeeNumberTaken(existing.get());
		}
		existing.ifPresent(employee -> problems.add(new FieldProblem(EMPLOYEE_NUMBER,
				FieldErrorCode.EMPLOYEE_NUMBER_TAKEN, takenArgs(employee),
				existingResourceDetails(employee))));
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, inFormOrder(problems));
		}
		return statusId.orElseThrow();
	}

	/**
	 * Whether the resource is on Baja, in which case its project is ignored.
	 *
	 * @param request the resource
	 * @return {@code true} on Baja
	 */
	public static boolean isTerminated(ResourceForm request) {
		return request.status() != null && TERMINATED.equals(request.status().strip().toUpperCase(Locale.ROOT));
	}

	/**
	 * The 409 error of a taken employee number, with a link to the existing record.
	 *
	 * @param existing the employee who already has the number
	 * @return the error
	 */
	public static ApiException employeeNumberTaken(Employee existing) {
		return new ApiException(ErrorCode.EMPLOYEE_NUMBER_TAKEN, takenArgs(existing),
				existingResourceDetails(existing));
	}

	/**
	 * Arguments of the "employee number taken" messages: the number and, in parentheses, who has it.
	 *
	 * @param existing the employee who already has the number
	 * @return the arguments
	 */
	private static List<Object> takenArgs(Employee existing) {
		return List.of(existing.getCode(), " (" + existing.getFullName() + ")");
	}

	private static Map<String, Object> existingResourceDetails(Employee existing) {
		return Map.of("existingResourceId", existing.getId(), "existingResourceName", existing.getFullName());
	}

	private Optional<Short> checkStatus(String status, List<FieldProblem> problems) {
		if (status == null || status.isBlank()) {
			return Optional.empty();
		}
		Optional<Short> statusId = catalogs.findStatusId(status.strip().toUpperCase(Locale.ROOT));
		if (statusId.isEmpty()) {
			problems.add(FieldProblem.of("status", FieldErrorCode.UNKNOWN_VALUE));
		}
		return statusId;
	}

	/** Id of the inactive reason "Cambio de rol", which only the user edit gives (V12). */
	private Short roleChangeReasonId() {
		return reasons.findByCode(ROLE_CHANGE).map(TerminationReason::getId).orElse(null);
	}

	/**
	 * The termination of a Baja. A record that left by role change keeps that reason although it is
	 * inactive; nobody can choose it by hand.
	 */
	private void checkTermination(TerminationRequest termination, LocalDate hireDate, boolean leftByRoleChange,
			List<FieldProblem> problems) {
		if (termination == null) {
			problems.add(FieldProblem.of("termination.date", FieldErrorCode.REQUIRED));
			problems.add(FieldProblem.of("termination.reasonId", FieldErrorCode.REQUIRED));
			return;
		}
		problems.addAll(ConstraintProblems.of(validator.validate(termination), "termination."));
		boolean keepsRoleChange = leftByRoleChange && termination.reasonId() != null
				&& termination.reasonId().equals(roleChangeReasonId());
		if (!keepsRoleChange) {
			checkCatalog(problems, "termination.reasonId", Catalog.TERMINATION_REASONS, termination.reasonId());
		}
		if (termination.date() != null && hireDate != null && termination.date().isBefore(hireDate)) {
			problems.add(FieldProblem.of("termination.date", FieldErrorCode.DATE_BEFORE_HIRE));
		}
	}

	private void checkAssignment(AssignmentRequest assignment, Long id, List<FieldProblem> problems) {
		problems.addAll(ConstraintProblems.of(validator.validate(assignment), "assignment."));
		if (assignment.projectId() != null) {
			projects.findById(assignment.projectId())
				.map(Project::isActive)
				.ifPresentOrElse(active -> addIf(!active, problems, "assignment.projectId", FieldErrorCode.INACTIVE_PROJECT),
						() -> problems.add(FieldProblem.of("assignment.projectId", FieldErrorCode.UNKNOWN_ID)));
		}
		if (assignment.leaderId() != null && assignment.leaderId().equals(id)) {
			problems.add(FieldProblem.of(ASSIGNMENT_LEADER, FieldErrorCode.SELF_LEADER));
		}
		else if (assignment.leaderId() != null) {
			employees.findById(assignment.leaderId())
				.ifPresentOrElse(leader -> checkLeader(leader, problems),
						() -> problems.add(FieldProblem.of(ASSIGNMENT_LEADER, FieldErrorCode.UNKNOWN_ID)));
		}
		checkCatalog(problems, "assignment.clientRoleId", Catalog.CLIENT_ROLES, assignment.clientRoleId());
		checkCatalog(problems, "assignment.equipmentId", Catalog.EQUIPMENT, assignment.equipmentId());
		checkEndDate(ASSIGNMENT_END_DATE, assignment.endDate(), assignment.isIndefinite(), problems);
	}

	/**
	 * An end date in the project: a date or "Indefinido", never both nor neither, and the date not before
	 * today. Shared by the edit form and the extension of an expired date, so both accept the same dates.
	 */
	private void checkEndDate(String field, LocalDate endDate, boolean indefinite, List<FieldProblem> problems) {
		if (indefinite && endDate != null) {
			problems.add(FieldProblem.of(field, FieldErrorCode.CONFLICTING_VALUES));
		}
		else if (!indefinite && endDate == null) {
			problems.add(FieldProblem.of(field, FieldErrorCode.REQUIRED));
		}
		else if (endDate != null && endDate.isBefore(LocalDate.now(clock))) {
			problems.add(FieldProblem.of(field, FieldErrorCode.DATE_IN_PAST));
		}
	}

	/**
	 * A lead on Baja is never valid, and neither is one who is not an NPD lead, even the lead saved today
	 * (SCRUM-242 HU-02 CA-11): the record is saved only with a current NPD lead.
	 */
	private static void checkLeader(Employee leader, List<FieldProblem> problems) {
		if (TERMINATED.equals(leader.getStatus().getCode())) {
			problems.add(FieldProblem.of(ASSIGNMENT_LEADER, FieldErrorCode.INACTIVE_LEADER));
		}
		else if (!leader.isNpdLead()) {
			problems.add(FieldProblem.of(ASSIGNMENT_LEADER, FieldErrorCode.NOT_NPD_LEADER));
		}
	}

	private void checkEmailFree(String email, Long id, List<FieldProblem> problems) {
		if (email == null || email.isBlank() || hasProblem(problems, "email")) {
			return;
		}
		boolean taken = id == null ? employees.existsByEmailIgnoreCase(email.strip())
				: employees.existsByEmailIgnoreCaseAndIdNot(email.strip(), id);
		if (taken) {
			problems.add(FieldProblem.of("email", FieldErrorCode.EMAIL_TAKEN));
		}
	}

	/** Another resource with the employee number; on an edit, the edited one does not count. */
	private Optional<Employee> findOtherWithNumber(String employeeNumber, Long id) {
		return id == null ? employees.findFirstByCodeIgnoreCase(employeeNumber)
				: employees.findFirstByCodeIgnoreCaseAndIdNot(employeeNumber, id);
	}

	private void checkCatalog(List<FieldProblem> problems, String field, Catalog catalog, Number id) {
		if (id == null) {
			return;
		}
		catalogs.findActive(catalog, id)
			.ifPresentOrElse(active -> addIf(!active, problems, field, FieldErrorCode.NOT_SPECIFIED_VALUE),
					() -> problems.add(FieldProblem.of(field, FieldErrorCode.UNKNOWN_ID)));
	}

	private static void addIf(boolean condition, List<FieldProblem> problems, String field, FieldErrorCode code) {
		if (condition) {
			problems.add(FieldProblem.of(field, code));
		}
	}

	private static boolean hasProblem(List<FieldProblem> problems, String field) {
		return problems.stream().anyMatch(problem -> problem.field().equals(field));
	}

	private static List<FieldProblem> inFormOrder(List<FieldProblem> problems) {
		return problems.stream().sorted(Comparator.comparingInt(ResourceRequestValidator::formPosition)).toList();
	}

	private static int formPosition(FieldProblem problem) {
		int position = FORM_ORDER.indexOf(problem.field());
		return position < 0 ? FORM_ORDER.size() : position;
	}

}
