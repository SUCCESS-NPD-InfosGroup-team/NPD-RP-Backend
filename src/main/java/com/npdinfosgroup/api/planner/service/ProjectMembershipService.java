package com.npdinfosgroup.api.planner.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.dto.request.AssignMembersCommand;
import com.npdinfosgroup.api.planner.dto.response.AssignMembersResponse;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.MemberSummary;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.Project;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ProjectRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.MemberAssignmentValidator;
import com.npdinfosgroup.api.planner.service.validator.MemberAssignmentValidator.ResolvedMember;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The team of a project (HU-08): adds or moves several people to it at once (SCRUM-127, CA-02 to CA-05).
 * <p>
 * All or nothing: every member is validated and its version checked before anything is written, and the
 * assignments and their audit rows are saved in one transaction.
 */
@Service
public class ProjectMembershipService {

	private static final Logger log = LoggerFactory.getLogger(ProjectMembershipService.class);

	private final ProjectRepository projects;

	private final EmployeeRepository employees;

	private final MemberAssignmentValidator validator;

	private final AuditService audit;

	private final ResourceMapper mapper;

	/**
	 * Creates the service.
	 *
	 * @param projects finds the target project
	 * @param employees saves the assignments
	 * @param validator checks the members and resolves their values
	 * @param audit records the changes and who made the last one
	 * @param mapper gives the audited values of a person
	 */
	ProjectMembershipService(ProjectRepository projects, EmployeeRepository employees,
			MemberAssignmentValidator validator, AuditService audit, ResourceMapper mapper) {
		this.projects = projects;
		this.employees = employees;
		this.validator = validator;
		this.audit = audit;
		this.mapper = mapper;
	}

	/**
	 * Adds or moves several people to a project; whoever changes project loses its client contact.
	 *
	 * @param command the project, the members with their values and versions, and who assigns them
	 * @return the project, the counts and each person with its new version
	 * @throws NotFoundException if the project does not exist
	 * @throws ValidationException if the project is inactive, or with every invalid row
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} with {@code members} if someone saved any
	 *         of the people after the version that was read
	 */
	@Transactional
	public AssignMembersResponse assign(AssignMembersCommand command) {
		Project project = projects.findById(command.projectId())
			.orElseThrow(() -> new NotFoundException(command.projectId()));
		if (!project.isActive()) {
			throw new ValidationException(MemberAssignmentValidator.MESSAGE_SCOPE,
					List.of(FieldProblem.of("projectId", FieldErrorCode.INACTIVE_PROJECT)));
		}
		List<ResolvedMember> members = validator.validate(project, command.request());
		checkVersions(members);
		List<Map<String, String>> before = new ArrayList<>();
		List<IdName> previous = new ArrayList<>();
		for (ResolvedMember member : members) {
			Employee employee = member.employee();
			before.add(mapper.auditValues(employee));
			previous.add(employee.getProject() == null ? null
					: new IdName(employee.getProjectId(), employee.getProject().getName()));
			write(member, project.getId());
		}
		save();
		List<MemberSummary> summaries = new ArrayList<>();
		for (int index = 0; index < members.size(); index++) {
			ResolvedMember member = members.get(index);
			Employee employee = member.employee();
			// Loads what the database set: the new version and the new project, lead and catalogs
			employees.refresh(employee);
			audit.recordChanges(ResourceQueryService.AUDIT_ENTITY, employee.getId(), before.get(index),
					mapper.auditValues(employee), command.actor());
			summaries.add(new MemberSummary(employee.getId(), employee.getFullName(), previous.get(index),
					member.endDate(), member.indefinite(), employee.getVersion()));
		}
		int added = (int) previous.stream().filter(Objects::isNull).count();
		log.info("{} people assigned to project {}, {} of them added", members.size(), project.getId(), added);
		return new AssignMembersResponse(new IdName(project.getId(), project.getName()),
				new IdName(project.getClient().getId(), project.getClient().getName()), members.size(), added,
				members.size() - added, summaries);
	}

	/** 409 if anyone was saved after the screen read them, listing each of them so the screen can reload. */
	private void checkVersions(List<ResolvedMember> members) {
		List<Map<String, Object>> changed = new ArrayList<>();
		for (int index = 0; index < members.size(); index++) {
			Employee employee = members.get(index).employee();
			if (!Objects.equals(members.get(index).version(), employee.getVersion())) {
				changed.add(changedMember(employee, index));
			}
		}
		if (!changed.isEmpty()) {
			throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of("members", changed));
		}
	}

	/** One person of the 409: its id and position, its current version, and who saved it and when. */
	private Map<String, Object> changedMember(Employee employee, int index) {
		Map<String, Object> member = new HashMap<>();
		member.put("employeeId", employee.getId());
		member.put("index", index);
		member.put("currentVersion", employee.getVersion());
		member.put("updatedAt", employee.getUpdatedAt());
		audit.findLastChange(ResourceQueryService.AUDIT_ENTITY, employee.getId())
			.ifPresent(change -> member.put("updatedBy", change.actor()));
		return member;
	}

	/** The new assignment of one person; the client contact belonged to the previous client. */
	private static void write(ResolvedMember member, long projectId) {
		Employee employee = member.employee();
		employee.setProjectId(projectId);
		employee.setLeaderId(member.leaderId());
		employee.setClientRoleId(member.clientRoleId());
		employee.setEquipmentProviderId(member.equipmentId());
		employee.setProjectEndDate(member.endDate());
		employee.setClientContactEmail(null);
	}

	/** Writes every assignment; Hibernate updates a row only if its version is still the one loaded. */
	private void save() {
		try {
			employees.flush();
		}
		catch (OptimisticLockingFailureException ex) {
			// Someone saved one of the people between the version check and this write
			throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of());
		}
	}

}
