package com.npdinfosgroup.api.planner.service;

import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.history.service.RoleHistoryService;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceRequest;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers a new collaborator and, if they already have one, their project (HU-01).
 * <p>
 * A resource is one {@code employee} row: the collaborator's data plus their current project, which
 * must already exist. Registering it, reading it back and auditing its initial values happen in one
 * transaction, so a failure saves nothing and the user can retry.
 */
@Service
public class ResourceRegistrationService {

	private static final Logger log = LoggerFactory.getLogger(ResourceRegistrationService.class);

	private final ResourceRequestValidator validator;

	private final EmployeeRepository employees;

	private final ResourceQueryService queries;

	private final AuditService audit;

	private final ResourceMapper mapper;

	private final RoleHistoryService roleHistory;

	/**
	 * Creates the service.
	 *
	 * @param validator checks the request
	 * @param employees saves the employee
	 * @param queries gives the situation of the saved record
	 * @param audit records the initial values
	 * @param mapper builds the response and the audited values
	 * @param roleHistory writes the initial role of the history
	 */
	ResourceRegistrationService(ResourceRequestValidator validator, EmployeeRepository employees,
			ResourceQueryService queries, AuditService audit, ResourceMapper mapper, RoleHistoryService roleHistory) {
		this.validator = validator;
		this.employees = employees;
		this.queries = queries;
		this.audit = audit;
		this.mapper = mapper;
		this.roleHistory = roleHistory;
	}

	/**
	 * Registers a resource.
	 * <p>
	 * On Baja the project is ignored: the person is saved without project. With another status and no
	 * assignment the person is saved "Sin proyecto". The situation is never received; the database
	 * calculates it.
	 *
	 * @param command the resource and who registers it
	 * @return the saved record, with version 0
	 * @throws ValidationException with every invalid field
	 * @throws ApiException {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} if the employee number is taken
	 */
	@Transactional
	public ResourceResponse register(RegisterResourceCommand command) {
		return register(command, false);
	}

	/**
	 * Registers a resource, marked as NPD lead or not. The mark is set before the insert, so the audited
	 * initial values include it (SCRUM-242 CA-20).
	 *
	 * @param command the resource and who registers it
	 * @param npdLead whether the new employee is an NPD lead
	 * @return the saved record, with version 0
	 * @throws ValidationException with every invalid field
	 * @throws ApiException {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} if the employee number is taken
	 */
	@Transactional
	public ResourceResponse register(RegisterResourceCommand command, boolean npdLead) {
		RegisterResourceRequest request = command.resource();
		short statusId = validator.validateNew(request);
		Employee employee = toEmployee(request, statusId);
		employee.setNpdLead(npdLead);
		try {
			employees.saveAndFlush(employee);
		}
		catch (DataIntegrityViolationException ex) {
			// Someone registered the same number between the check and the insert
			if (ResourceFields.isCodeConflict(ex)) {
				throw new ApiException(ErrorCode.EMPLOYEE_NUMBER_TAKEN, List.of(employee.getCode(), ""), Map.of());
			}
			throw ex;
		}
		long id = employee.getId();
		// Loads what the database set: generated columns and the names of the related catalogs
		employees.refresh(employee);
		ResourceResponse response = mapper.toResponse(employee, queries.situationOf(id), command.actor(), 0);
		audit.recordCreation(ResourceQueryService.AUDIT_ENTITY, id, mapper.auditValues(response), command.actor());
		roleHistory.recordInitialRole(id, employee.getHireDate(), mapper.roleOf(employee), command.actor());
		log.info("Resource {} registered", id);
		return response;
	}

	private static Employee toEmployee(RegisterResourceRequest request, short statusId) {
		Employee employee = new Employee();
		ResourceFields.copy(request, statusId, employee);
		return employee;
	}

}
