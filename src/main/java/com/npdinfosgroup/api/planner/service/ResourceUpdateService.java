package com.npdinfosgroup.api.planner.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.npdinfosgroup.api.history.dto.RoleSnapshot;
import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.history.service.RoleHistoryService;
import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateCommand;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.UpdateResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.UpdateResourceRequest;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Edits the record of a resource (HU-02), or only registers its departure (HU-09) or extends its expired
 * end date (HU-12), and audits every field that changed.
 * <p>
 * The edit replaces the whole record with the one the form sends. It is saved only if nobody saved the
 * record after the user read it (its {@code version}), so two people editing at once never overwrite
 * each other silently. Saving and auditing happen in one transaction: either both are saved or nothing
 * is.
 */
@Service
public class ResourceUpdateService {

	private static final Logger log = LoggerFactory.getLogger(ResourceUpdateService.class);

	/** Audit action of an edit. */
	private static final String UPDATE = "UPDATE";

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
	 * @param employees loads and saves the employee
	 * @param queries gives the situation of the saved record
	 * @param audit records the changes and who made the last one
	 * @param mapper builds the response and the audited values
	 * @param roleHistory writes the role-change entries of the history
	 */
	ResourceUpdateService(ResourceRequestValidator validator, EmployeeRepository employees,
			ResourceQueryService queries, AuditService audit, ResourceMapper mapper, RoleHistoryService roleHistory) {
		this.validator = validator;
		this.employees = employees;
		this.queries = queries;
		this.audit = audit;
		this.mapper = mapper;
		this.roleHistory = roleHistory;
	}

	/**
	 * Edits a resource.
	 * <p>
	 * Changing the project moves the person to it: there is one project at a time, and the audit keeps
	 * the previous and the new one. On Baja the person leaves their project. An edit that changes
	 * nothing saves nothing and leaves no audit rows.
	 *
	 * @param command the resource id, its new values with the version that was read, and who edits it
	 * @return the saved record, with its new version
	 * @throws NotFoundException if the resource does not exist
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if someone saved the record after
	 *         the version that was read, or {@link ErrorCode#EMPLOYEE_NUMBER_TAKEN} if another resource
	 *         has the employee number
	 * @throws ValidationException with every invalid field
	 */
	@Transactional
	public ResourceResponse update(UpdateResourceCommand command) {
		long id = command.id();
		UpdateResourceRequest request = command.resource();
		Employee employee = employees.findDetailedById(id).orElseThrow(() -> new NotFoundException(id));
		// A stale form is reported before its fields: they may be wrong only because the record changed
		if (request.version() != null && !request.version().equals(employee.getVersion())) {
			throw concurrentModification(employee);
		}
		short statusId = validator.validateUpdate(id, request, employee.getTerminationReasonId(), employee.isNpdLead());
		Before before = before(employee);
		ResourceFields.copy(request, statusId, employee);
		if (request.npdLead() != null) {
			employee.setNpdLead(request.npdLead());
		}
		return saveAndAudit(employee, before, command.actor());
	}

	/**
	 * Registers the departure of a resource from its detail (HU-09): it goes on Baja with its
	 * termination date and reason and leaves its project, the same record an edit to Baja gives. The
	 * people this resource leads keep it as their lead.
	 *
	 * @param command the resource id, the version that was read, the termination date and reason, and
	 *        who registers it
	 * @return the saved record, with its new version
	 * @throws NotFoundException if the resource does not exist
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if someone saved the record after
	 *         the version that was read, or {@link ErrorCode#RESOURCE_TERMINATED} if it is already on Baja
	 * @throws ValidationException with every invalid field
	 */
	@Transactional
	public ResourceResponse terminate(TerminateResourceCommand command) {
		long id = command.id();
		Employee employee = employees.findDetailedById(id).orElseThrow(() -> new NotFoundException(id));
		// Checked first: a resource put on Baja by someone else meanwhile is a concurrent change
		if (command.version() != null && !command.version().equals(employee.getVersion())) {
			throw concurrentModification(employee);
		}
		if (ResourceRequestValidator.TERMINATED.equals(employee.getStatus().getCode())) {
			throw new ApiException(ErrorCode.RESOURCE_TERMINATED, List.of(), Map.of());
		}
		short terminatedId = validator.validateTermination(command, employee.getHireDate());
		Before before = before(employee);
		employee.setStatusId(terminatedId);
		employee.setTerminationDate(command.terminationDate());
		employee.setTerminationReasonId(command.reasonId());
		ResourceFields.leaveProject(employee);
		return saveAndAudit(employee, before, command.actor());
	}

	/**
	 * Extends the end date of a resource Pendiente de confirmación from its detail (HU-12): only its
	 * project end date changes, to a new date or "Indefinido", so it is Asignado again.
	 * <p>
	 * Whether it is pending comes from {@code resource_v}, the same situation the detail showed. A
	 * resource on Baja is rejected too, even if an imported record kept its project and a past date.
	 *
	 * @param command the resource id, the version that was read, the new end date or "Indefinido", and
	 *        who extends it
	 * @return the saved record, with its new version and situation
	 * @throws NotFoundException if the resource does not exist
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if someone saved the record after
	 *         the version that was read, or {@link ErrorCode#NOT_PENDING_CONFIRMATION} if it is not
	 *         Pendiente de confirmación
	 * @throws ValidationException with every invalid field
	 */
	@Transactional
	public ResourceResponse extendEndDate(ExtendEndDateCommand command) {
		long id = command.id();
		Employee employee = employees.findDetailedById(id).orElseThrow(() -> new NotFoundException(id));
		// Checked first: a resource extended by someone else meanwhile is a concurrent change
		if (command.version() != null && !command.version().equals(employee.getVersion())) {
			throw concurrentModification(employee);
		}
		if (ResourceRequestValidator.TERMINATED.equals(employee.getStatus().getCode())
				|| !queries.isPendingConfirmation(id)) {
			throw new ApiException(ErrorCode.NOT_PENDING_CONFIRMATION, List.of(), Map.of());
		}
		validator.validateExtension(command);
		Before before = before(employee);
		employee.setProjectEndDate(command.indefinite() ? null : command.endDate());
		return saveAndAudit(employee, before, command.actor());
	}

	/**
	 * Sets the Talent Review result of a resource from its latest evaluation (SCRUM-249 CA-04), audited like
	 * an edit. Runs in the caller's transaction, so if the evaluation is not saved this change is not either.
	 * <p>
	 * There is no version to compare: the evaluation form does not read the record. A save of the record
	 * between the load and the write still gives a conflict. The value is not checked here: the caller
	 * validated it against the catalog. The same value as before saves nothing and leaves no audit row.
	 *
	 * @param id the resource
	 * @param talentReviewId the Talent Review result to set
	 * @param actor who logged the evaluation
	 * @throws NotFoundException if the resource does not exist
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if someone saved the record meanwhile
	 */
	@Transactional
	public void updateTalentReview(long id, short talentReviewId, String actor) {
		Employee employee = employees.findDetailedById(id).orElseThrow(() -> new NotFoundException(id));
		Before before = before(employee);
		employee.setTalentReviewId(talentReviewId);
		saveAndAudit(employee, before, actor);
	}

	/** What an edit needs to know from before the change: the audited values, the role and the hire date. */
	private record Before(Map<String, String> audit, RoleSnapshot role, LocalDate hireDate) {
	}

	private Before before(Employee employee) {
		return new Before(mapper.auditValues(employee), mapper.roleOf(employee), employee.getHireDate());
	}

	/**
	 * Saves the changed employee, audits every field that changed against the values before the
	 * change, writes the role-change entry if the role or level changed, and builds the response.
	 * Without changes nothing is audited or written and the last actor is kept. Everything is saved in the
	 * caller's transaction: if the entry cannot be written, the change is not saved either.
	 */
	private ResourceResponse saveAndAudit(Employee employee, Before before, String actor) {
		long id = employee.getId();
		save(employee);
		// Loads what the database set: the new version, generated columns and the related catalogs
		employees.refresh(employee);
		int changes = audit.recordChanges(ResourceQueryService.AUDIT_ENTITY, id, before.audit(),
				mapper.auditValues(employee), actor);
		if (changes > 0) {
			roleHistory.recordRoleChange(id, before.role(), mapper.roleOf(employee), actor);
			if (!Objects.equals(before.hireDate(), employee.getHireDate())) {
				roleHistory.moveInitialRole(id, employee.getHireDate());
			}
		}
		String updatedBy = changes > 0 ? actor : audit.findLastActor(ResourceQueryService.AUDIT_ENTITY, id).orElse(null);
		log.info("Resource {} saved, {} field(s) changed", id, changes);
		return mapper.toResponse(employee, queries.situationOf(id), updatedBy, queries.collaboratorsOf(id));
	}

	/**
	 * Writes the changes. Hibernate only updates the row if some value changed, and only if its version
	 * is still the one that was loaded.
	 */
	private void save(Employee employee) {
		try {
			employees.flush();
		}
		catch (OptimisticLockingFailureException ex) {
			// Someone saved the record between the version check and this write
			throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of());
		}
		catch (DataIntegrityViolationException ex) {
			// Someone registered the same number between the validation and this write
			if (ResourceFields.isCodeConflict(ex)) {
				throw new ApiException(ErrorCode.EMPLOYEE_NUMBER_TAKEN, List.of(employee.getCode(), ""), Map.of());
			}
			throw ex;
		}
	}

	/**
	 * The 409 of a stale form, with what the frontend needs to tell the user: the current version, who
	 * saved it, when, and which fields they changed.
	 */
	private ApiException concurrentModification(Employee current) {
		Map<String, Object> properties = new HashMap<>();
		properties.put("currentVersion", current.getVersion());
		if (current.getUpdatedAt() != null) {
			properties.put("updatedAt", current.getUpdatedAt());
		}
		audit.findLastChange(ResourceQueryService.AUDIT_ENTITY, current.getId()).ifPresent(change -> {
			properties.put("updatedBy", change.actor());
			// A registration lists every initial value, which says nothing about what changed
			if (UPDATE.equals(change.action())) {
				properties.put("updatedFields", change.fields());
			}
		});
		return new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), properties);
	}

}
