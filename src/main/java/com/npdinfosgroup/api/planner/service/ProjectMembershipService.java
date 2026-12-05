package com.npdinfosgroup.api.planner.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

import com.npdinfosgroup.api.history.dto.RoleSnapshot;
import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.history.service.RoleHistoryService;
import com.npdinfosgroup.api.planner.dto.request.AssignMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.MemberRef;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersCommand;
import com.npdinfosgroup.api.planner.dto.response.AssignMembersResponse;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.IdNameVersion;
import com.npdinfosgroup.api.planner.dto.response.MemberSummary;
import com.npdinfosgroup.api.planner.dto.response.RemoveMembersResponse;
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
 * The team of a project (HU-08): adds, moves or removes several people at once (SCRUM-127, CA-02 to CA-06).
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

	private final RoleHistoryService roleHistory;

	/**
	 * Creates the service.
	 *
	 * @param projects finds the target project
	 * @param employees saves the assignments
	 * @param validator checks the members and resolves their values
	 * @param audit records the changes and who made the last one
	 * @param mapper gives the audited values of a person
	 * @param roleHistory writes the role-change entries of the history
	 */
	ProjectMembershipService(ProjectRepository projects, EmployeeRepository employees,
			MemberAssignmentValidator validator, AuditService audit, ResourceMapper mapper,
			RoleHistoryService roleHistory) {
		this.projects = projects;
		this.employees = employees;
		this.validator = validator;
		this.audit = audit;
		this.mapper = mapper;
		this.roleHistory = roleHistory;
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
		List<Employee> people = members.stream().map(ResolvedMember::employee).toList();
		checkVersions(people, members.stream().map(ResolvedMember::version).toList());
		List<IdName> previous = people.stream()
			.map(employee -> employee.getProject() == null ? null
					: new IdName(employee.getProjectId(), employee.getProject().getName()))
			.toList();
		writeAndAudit(people, index -> write(members.get(index), project.getId()), command.actor());
		List<MemberSummary> summaries = new ArrayList<>();
		for (int index = 0; index < members.size(); index++) {
			ResolvedMember member = members.get(index);
			Employee employee = member.employee();
			summaries.add(new MemberSummary(employee.getId(), employee.getFullName(), previous.get(index),
					member.endDate(), member.indefinite(), employee.getVersion()));
		}
		int added = (int) previous.stream().filter(Objects::isNull).count();
		log.info("{} people assigned to project {}, {} of them added", members.size(), project.getId(), added);
		return new AssignMembersResponse(new IdName(project.getId(), project.getName()),
				new IdName(project.getClient().getId(), project.getClient().getName()), members.size(), added,
				members.size() - added, summaries);
	}

	/**
	 * Removes several people from a project: each one becomes «Sin proyecto», losing the project, its NPD
	 * lead, role, end date and client contact; the laptop is kept.
	 *
	 * @param command the project, the people with their versions, and who removes them
	 * @return the project and each person with its new version
	 * @throws NotFoundException if the project does not exist
	 * @throws ValidationException with every invalid row
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} with {@code members} if someone saved any
	 *         of the people after the version that was read
	 */
	@Transactional
	public RemoveMembersResponse remove(RemoveMembersCommand command) {
		Project project = projects.findById(command.projectId())
			.orElseThrow(() -> new NotFoundException(command.projectId()));
		List<Employee> people = validator.validateRemoval(project, command.request());
		checkVersions(people, command.request().members().stream().map(MemberRef::version).toList());
		writeAndAudit(people, index -> leave(people.get(index)), command.actor());
		log.info("{} people removed from project {}", people.size(), project.getId());
		return new RemoveMembersResponse(new IdName(project.getId(), project.getName()), people.size(), people.stream()
			.map(employee -> new IdNameVersion(employee.getId(), employee.getFullName(), employee.getVersion()))
			.toList());
	}

	/**
	 * Changes every person in one write, audits each one like "Editar recurso" and writes the role-change
	 * entry of each one whose role or level changed, all in the caller's transaction; afterwards each person
	 * holds what the database saved, with its new version.
	 */
	private void writeAndAudit(List<Employee> people, IntConsumer change, String actor) {
		List<Map<String, String>> before = people.stream().map(mapper::auditValues).toList();
		List<RoleSnapshot> roles = people.stream().map(mapper::roleOf).toList();
		for (int index = 0; index < people.size(); index++) {
			change.accept(index);
		}
		save();
		for (int index = 0; index < people.size(); index++) {
			Employee employee = people.get(index);
			// Loads what the database set: the new version and the new project, lead and catalogs
			employees.refresh(employee);
			audit.recordChanges(ResourceQueryService.AUDIT_ENTITY, employee.getId(), before.get(index),
					mapper.auditValues(employee), actor);
			roleHistory.recordRoleChange(employee.getId(), roles.get(index), mapper.roleOf(employee), actor);
		}
	}

	/** 409 if anyone was saved after the screen read them, listing each of them so the screen can reload. */
	private void checkVersions(List<Employee> people, List<Integer> versions) {
		List<Map<String, Object>> changed = new ArrayList<>();
		for (int index = 0; index < people.size(); index++) {
			Employee employee = people.get(index);
			if (!Objects.equals(versions.get(index), employee.getVersion())) {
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

	/** A person leaves its project: «Sin proyecto», without project data; the laptop is kept. */
	private static void leave(Employee employee) {
		employee.setProjectId(null);
		employee.setLeaderId(null);
		employee.setClientRoleId(null);
		employee.setProjectEndDate(null);
		employee.setClientContactEmail(null);
	}

	/** Writes every change; Hibernate updates a row only if its version is still the one loaded. */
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
