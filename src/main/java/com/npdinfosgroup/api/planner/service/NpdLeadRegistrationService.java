package com.npdinfosgroup.api.planner.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.planner.dto.request.RegisterNpdLeadCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterNpdLeadRequest;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceRequest;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers an NPD lead from Recursos (SCRUM-242, HU-01 CA-16 to CA-20): only their employee record,
 * marked as NPD lead, without project, lead of their own, platform user or email (decision T-21).
 * <p>
 * The record is validated, saved and audited as any new resource, so an NPD lead looks the same as a
 * collaborator registered with "Sin proyecto por ahora", plus the mark.
 */
@Service
public class NpdLeadRegistrationService {

	/** Values of the {@code reason} property of {@link ErrorCode#NPD_LEAD_EMPLOYEE_EXISTS}. */
	static final String ALREADY_NPD_LEAD = "ALREADY_NPD_LEAD";

	static final String NOT_NPD_LEAD = "NOT_NPD_LEAD";

	static final String TERMINATED = "TERMINATED";

	private static final String ACTIVE = "ACTIVO";

	private final EmployeeRepository employees;

	private final ResourceRegistrationService registration;

	private final ResourceRequestValidator validator;

	/**
	 * Creates the service.
	 *
	 * @param employees finds an employee who already has the number or the email
	 * @param registration validates, saves and audits the record as a new resource
	 * @param validator checks the other fields when the status is Baja
	 */
	NpdLeadRegistrationService(EmployeeRepository employees, ResourceRegistrationService registration,
			ResourceRequestValidator validator) {
		this.employees = employees;
		this.registration = registration;
		this.validator = validator;
	}

	/**
	 * Registers an NPD lead. An employee who already has the N° de empleado or the email is reported
	 * first, before the other fields: the person exists, so nothing of the form would be saved (CA-19).
	 *
	 * @param command the lead's data and who registers them
	 * @return the saved record, marked as NPD lead, with version 0
	 * @throws ApiException {@link ErrorCode#NPD_LEAD_EMPLOYEE_EXISTS} if the number or the email belongs to
	 *         an employee, or {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} if someone registers the number
	 *         meanwhile; nothing is created
	 * @throws ValidationException with every invalid field, Estado Baja included; nothing is created
	 */
	@Transactional
	public ResourceResponse register(RegisterNpdLeadCommand command) {
		RegisterNpdLeadRequest lead = command.lead();
		Optional<Employee> existing = findExisting(lead);
		if (existing.isPresent()) {
			throw existingEmployee(existing.get());
		}
		RegisterResourceRequest resource = toResource(lead, lead.status());
		if (!ResourceRequestValidator.isTerminated(resource)) {
			return registration.register(new RegisterResourceCommand(resource, command.actor()), true);
		}
		// A lead cannot start on Baja: the form is checked as Activo, to report the other fields too
		List<FieldProblem> problems = new ArrayList<>();
		try {
			validator.validateNew(toResource(lead, ACTIVE));
		}
		catch (ValidationException ex) {
			problems.addAll(ex.getProblems());
		}
		// Estado is the last field of this form, so the summary stays in form order
		problems.add(FieldProblem.of("status", FieldErrorCode.UNKNOWN_VALUE));
		throw new ValidationException(ResourceRequestValidator.MESSAGE_SCOPE, problems);
	}

	/** The employee with the N° de empleado, otherwise the one with the email. */
	private Optional<Employee> findExisting(RegisterNpdLeadRequest lead) {
		Optional<Employee> byNumber = isBlank(lead.employeeNumber()) ? Optional.empty()
				: employees.findFirstByCodeIgnoreCase(lead.employeeNumber().strip());
		if (byNumber.isPresent() || isBlank(lead.email())) {
			return byNumber;
		}
		return employees.findFirstByEmailIgnoreCase(lead.email().strip());
	}

	/**
	 * The 409 of a person who already has an employee record. Baja wins over the mark: an NPD lead on Baja
	 * cannot be chosen either, so it is an error and not a record to open.
	 */
	private static ApiException existingEmployee(Employee existing) {
		String reason = ResourceRequestValidator.TERMINATED.equals(existing.getStatus().getCode()) ? TERMINATED
				: existing.isNpdLead() ? ALREADY_NPD_LEAD : NOT_NPD_LEAD;
		return new ApiException(ErrorCode.NPD_LEAD_EMPLOYEE_EXISTS,
				List.of(existing.getFullName(), new DefaultMessageSourceResolvable("npdLead.exists." + reason)),
				Map.of("reason", reason, "existingResourceId", existing.getId(), "existingResourceName",
						existing.getFullName()));
	}

	/** The fields that are not asked for are left empty; an NPD lead does not start on probation. */
	private static RegisterResourceRequest toResource(RegisterNpdLeadRequest lead, String status) {
		String code = status == null ? null : status.strip().toUpperCase(Locale.ROOT);
		return new RegisterResourceRequest(lead.employeeNumber(), lead.name(), lead.email(), null, lead.positionId(),
				null, null, lead.workModeId(), lead.genderId(), null, lead.hireDate(), false, code, null, null);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

}
