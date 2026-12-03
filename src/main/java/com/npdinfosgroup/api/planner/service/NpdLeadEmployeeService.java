package com.npdinfosgroup.api.planner.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.dto.response.NpdLeadEmployeeSummary;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The employee record of NPD lead users, for the {@code access} module (Usuarios). Users and employees
 * are linked by {@code app_user.employee_id}; this service is the only way {@code access} reads or
 * changes the employee side. See {@code docs/specs/SCRUM-53/design.md} §4.
 * <p>
 * Since SCRUM-242 NPD leads are registered in Recursos and Usuarios no longer creates their records: an
 * NPD lead user created before only reads its record and renames it. The rename is audited as a resource
 * edit and joins the transaction of the user edit: both are saved, or neither.
 */
@Service
public class NpdLeadEmployeeService {

	private final EmployeeRepository employees;

	private final AuditService audit;

	private final ResourceMapper mapper;

	/**
	 * Creates the service.
	 *
	 * @param employees the employee records
	 * @param audit records the changes
	 * @param mapper gives the audited values of a record
	 */
	NpdLeadEmployeeService(EmployeeRepository employees, AuditService audit, ResourceMapper mapper) {
		this.employees = employees;
		this.audit = audit;
		this.mapper = mapper;
	}

	/**
	 * The employee records of some users, each with how many collaborators still have them as lead (Baja
	 * excluded): what the user list shows and what must be reassigned when an NPD lead changes role.
	 *
	 * @param employeeIds ids of the linked employee records; may be empty
	 * @return the summary of each record found, by employee id
	 */
	@Transactional(readOnly = true)
	public Map<Long, NpdLeadEmployeeSummary> summaries(Collection<Long> employeeIds) {
		if (employeeIds.isEmpty()) {
			return Map.of();
		}
		return employees.findNpdLeadEmployees(employeeIds, ResourceRequestValidator.TERMINATED)
			.stream()
			.map(row -> new NpdLeadEmployeeSummary(row.id(), row.employeeNumber(), row.statusCode(),
					row.collaborators()))
			.collect(Collectors.toMap(NpdLeadEmployeeSummary::id, Function.identity()));
	}

	/**
	 * Gives the record the new name of its user (HU-11 CA-04), so the user list and Recursos show the
	 * same name.
	 *
	 * @param employeeId id of the record
	 * @param fullName the new name, already validated and trimmed
	 * @param actor who renames the user, for the audit
	 * @throws NotFoundException if the record does not exist
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if it is saved meanwhile from Recursos
	 */
	@Transactional
	public void rename(long employeeId, String fullName, String actor) {
		change(employeeId, actor, employee -> employee.setFullName(fullName));
	}

	/**
	 * Applies a change to a record and audits it as a resource edit: the values before, the change, the
	 * write (checked against the version that was loaded) and the values after.
	 */
	private void change(long employeeId, String actor, Consumer<Employee> edit) {
		Employee employee = employees.findDetailedById(employeeId).orElseThrow(() -> new NotFoundException(employeeId));
		Map<String, String> before = mapper.auditValues(employee);
		edit.accept(employee);
		try {
			employees.flush();
		}
		catch (OptimisticLockingFailureException ex) {
			throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of());
		}
		// Loads the names of the new status, reason and so on, for the audited values
		employees.refresh(employee);
		audit.recordChanges(ResourceQueryService.AUDIT_ENTITY, employeeId, before, mapper.auditValues(employee), actor);
	}

}
