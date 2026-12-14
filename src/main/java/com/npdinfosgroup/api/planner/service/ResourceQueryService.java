package com.npdinfosgroup.api.planner.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ItemsResponse;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.dto.response.RoleHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.ResourceSituation;
import com.npdinfosgroup.api.planner.persistence.entity.RosterEntry;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.GenderRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceSituationRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceStatusRepository;
import com.npdinfosgroup.api.planner.persistence.repository.RosterEntryRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the full record of a resource, as the registration and edit forms show it.
 */
@Service
public class ResourceQueryService {

	/** Name of the employee table in the audit log. */
	static final String AUDIT_ENTITY = "employee";

	/** The situations {@code resource_v} calculates, in the order of the «Recursos por situación» chart. */
	static final List<String> SITUATIONS = List.of("ASIGNADO", "PENDIENTE_CONFIRMACION", "SIN_PROYECTO", "LIDER_NPD");

	/** Code of the «No especificado» part of the gender chart: people without an active gender. */
	static final String GENDER_NOT_SPECIFIED = "NO_ESPECIFICADO";

	private final EmployeeRepository employees;

	private final ResourceSituationRepository situations;

	private final RosterEntryRepository roster;

	private final ResourceStatusRepository statuses;

	private final GenderRepository genders;

	private final AuditService audit;

	private final ResourceMapper mapper;

	private final MessageSource messages;

	/**
	 * Creates the service.
	 *
	 * @param employees the stored resources
	 * @param situations the situation calculated for each resource
	 * @param roster the rows Recursos lists, for the counts per client, situation and role
	 * @param statuses the Estado catalog, for the counts per status
	 * @param genders the gender catalog, for the counts per gender
	 * @param audit gives who changed the resource last
	 * @param mapper builds the response
	 * @param messages labels of the situations and of the «No especificado» gender
	 */
	ResourceQueryService(EmployeeRepository employees, ResourceSituationRepository situations,
			RosterEntryRepository roster, ResourceStatusRepository statuses, GenderRepository genders,
			AuditService audit, ResourceMapper mapper, MessageSource messages) {
		this.employees = employees;
		this.situations = situations;
		this.roster = roster;
		this.statuses = statuses;
		this.genders = genders;
		this.audit = audit;
		this.mapper = mapper;
		this.messages = messages;
	}

	/**
	 * The full record of a resource.
	 *
	 * @param id employee id
	 * @return the record, with its calculated situation and who changed it last
	 * @throws NotFoundException if the resource does not exist
	 */
	@Transactional(readOnly = true)
	public ResourceResponse get(long id) {
		Employee employee = employees.findDetailedById(id).orElseThrow(() -> new NotFoundException(id));
		return mapper.toResponse(employee, situationOf(id), audit.findLastActor(AUDIT_ENTITY, id).orElse(null),
				collaboratorsOf(id));
	}

	/**
	 * How many employees have a resource as NPD lead, Baja excluded: the people to reassign if the lead
	 * is unmarked (SCRUM-242 HU-02 CA-12).
	 *
	 * @param id employee id of the lead
	 * @return the number of collaborators
	 */
	@Transactional(readOnly = true)
	public long collaboratorsOf(long id) {
		return employees.countByLeaderIdAndStatus_CodeNot(id, ResourceRequestValidator.TERMINATED);
	}

	/**
	 * How many current collaborators there are, for the «Recursos activos» card of the Tablero
	 * (SCRUM-256): everyone not on Baja, Licencia included, with or without a project, among the people
	 * that match the filters.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return the number of collaborators
	 */
	@Transactional(readOnly = true)
	public long countCurrent(ResourceCountFilter filter) {
		return roster.countCurrent(ResourceRequestValidator.TERMINATED,
				filter.clientId(), filter.status(), filter.clientRoleId(), filter.withoutClientRole());
	}

	/**
	 * How many current collaborators have no role in the client, for the «Rol no especificado» card of
	 * the Tablero (SCRUM-256). Same people as {@link #countCurrent(ResourceCountFilter)}; with a role in the
	 * filter, nobody.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return the number of collaborators without a role
	 */
	@Transactional(readOnly = true)
	public long countCurrentWithoutClientRole(ResourceCountFilter filter) {
		return roster.countCurrent(ResourceRequestValidator.TERMINATED,
				filter.clientId(), filter.status(), filter.clientRoleId(), true);
	}

	/**
	 * The NPD leads that can be chosen for a collaborator: employees who lead at least one and are not
	 * on Baja, by name.
	 *
	 * @return the leads
	 */
	@Transactional(readOnly = true)
	public ItemsResponse<IdName> findNpdLeads() {
		return new ItemsResponse<>(employees.findNpdLeadsExcludingStatus(ResourceRequestValidator.TERMINATED)
			.stream()
			.map(lead -> new IdName(lead.getId(), lead.getFullName()))
			.toList());
	}

	/**
	 * How many current collaborators each client has, for the "Recursos por cliente" chart of the Tablero
	 * (SCRUM-256). Baja is left out and Licencia counted; each count equals what Recursos lists when
	 * filtered by that client without Baja. The imported «No especificado» client, inactive, is not a bar.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return one entry per client with collaborators, from the largest to the smallest, ties by name;
	 * empty without collaborators
	 */
	@Transactional(readOnly = true)
	public List<ClientHeadcountResponse> clientHeadcounts(ResourceCountFilter filter) {
		return roster.countByClient(ResourceRequestValidator.TERMINATED,
				filter.clientId(), filter.status(), filter.clientRoleId(), filter.withoutClientRole())
			.stream()
			.map(row -> new ClientHeadcountResponse(row.clientId(), row.clientName(), row.internal(),
					row.resources()))
			.toList();
	}

	/**
	 * How many records each Estado has, for the «Recursos por estado» chart of the Tablero (SCRUM-258).
	 * Every record counts, Baja included, and every status of the catalog is returned, 0 included.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return one entry per status, in the catalog order (Activo, Licencia, Baja), with its catalog name
	 */
	@Transactional(readOnly = true)
	public List<CategoryHeadcountResponse> statusHeadcounts(ResourceCountFilter filter) {
		return statuses
			.headcounts(filter.clientId(), filter.status(), filter.clientRoleId(), filter.withoutClientRole())
			.stream()
			.map(row -> new CategoryHeadcountResponse(row.code(), row.name(), row.resources()))
			.toList();
	}

	/**
	 * How many current collaborators each situation has, for the «Recursos por situación» chart of the
	 * Tablero (SCRUM-258). Baja is left out and Licencia counted, so the four add up to
	 * {@link #countCurrent(ResourceCountFilter)}.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return the four situations in their chart order, each with its label and 0 when nobody is there
	 */
	@Transactional(readOnly = true)
	public List<CategoryHeadcountResponse> situationHeadcounts(ResourceCountFilter filter) {
		Map<String, Long> counts = roster.countBySituation(ResourceRequestValidator.TERMINATED,
				filter.clientId(), filter.status(), filter.clientRoleId(), filter.withoutClientRole())
			.stream()
			.collect(Collectors.toMap(CodeHeadcount::code, CodeHeadcount::resources));
		Locale locale = LocaleContextHolder.getLocale();
		return SITUATIONS.stream()
			.map(code -> new CategoryHeadcountResponse(code,
					messages.getMessage("resource.situation." + code, null, code, locale), counts.getOrDefault(code, 0L)))
			.toList();
	}

	/**
	 * How many current collaborators each role in the client has, for the «Recursos por rol» chart of the
	 * Tablero (SCRUM-258). People without a role are
	 * {@link #countCurrentWithoutClientRole(ResourceCountFilter)}, so the roles plus it add up to
	 * {@link #countCurrent(ResourceCountFilter)}.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return one entry per role with collaborators, from the largest to the smallest, ties by name; empty
	 * without collaborators with a role
	 */
	@Transactional(readOnly = true)
	public List<RoleHeadcountResponse> roleHeadcounts(ResourceCountFilter filter) {
		return roster.countByClientRole(ResourceRequestValidator.TERMINATED,
				filter.clientId(), filter.status(), filter.clientRoleId(), filter.withoutClientRole())
			.stream()
			.map(row -> new RoleHeadcountResponse(row.roleId(), row.roleName(), row.resources()))
			.toList();
	}

	/**
	 * How many current collaborators each gender has, for the «Distribución por género» chart of the
	 * Tablero (SCRUM-110). Baja is left out and Licencia counted. People without a gender, or with an
	 * inactive one, are not dropped: they are the «No especificado» entry, so every entry adds up to
	 * {@link #countCurrent(ResourceCountFilter)} with the same filter.
	 *
	 * @param filter the filters of the Tablero (SCRUM-262), or {@link ResourceCountFilter#NONE}
	 * @return every active gender of the catalog in its order (F, M), 0 included, then «No especificado»,
	 * also with 0 when nobody is there
	 */
	@Transactional(readOnly = true)
	public List<CategoryHeadcountResponse> genderHeadcounts(ResourceCountFilter filter) {
		List<CategoryHeadcountResponse> rows = new ArrayList<>(genders
			.activeHeadcounts(ResourceRequestValidator.TERMINATED, filter.clientId(), filter.status(),
					filter.clientRoleId(), filter.withoutClientRole())
			.stream()
			.map(row -> new CategoryHeadcountResponse(row.code(), row.name(), row.resources()))
			.toList());
		String label = messages.getMessage("resource.gender." + GENDER_NOT_SPECIFIED, null, GENDER_NOT_SPECIFIED,
				LocaleContextHolder.getLocale());
		rows.add(new CategoryHeadcountResponse(GENDER_NOT_SPECIFIED, label,
				employees.countWithoutActiveGender(ResourceRequestValidator.TERMINATED, filter.clientId(),
						filter.status(), filter.clientRoleId(), filter.withoutClientRole())));
		return List.copyOf(rows);
	}

	/**
	 * The collaborators a monthly report counts (SCRUM-265): not on Baja, Licencia included, NPD leads with
	 * or without a project, and everyone else whose project belongs to an active client.
	 *
	 * @return the people, by name, with their client, project and NPD lead as Recursos shows them
	 */
	@Transactional(readOnly = true)
	public List<RosterPerson> monthlyRoster() {
		return roster.findMonthlyRoster(ResourceRequestValidator.TERMINATED).stream().map(this::toPerson).toList();
	}

	/**
	 * Some people as Recursos shows them, whatever their status: the departures of a monthly report name
	 * people who may be on Baja by now.
	 *
	 * @param ids employee ids
	 * @return the people that exist, in no given order
	 */
	@Transactional(readOnly = true)
	public List<RosterPerson> findPeople(Collection<Long> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		return roster.findByIdIn(ids).stream().map(this::toPerson).toList();
	}

	private RosterPerson toPerson(RosterEntry row) {
		return new RosterPerson(row.getId(), row.getEmployeeCode(), row.getFullName(), row.getClientName(),
				row.getProjectName(), row.getLeaderName(), row.getAssignmentStartDate(), row.isNpdLead());
	}

	/**
	 * What {@code resource_v} calculates for a resource: its situation (Asignado, Pendiente de
	 * confirmación, Sin proyecto) and the start of its assignment. Runs inside the caller's transaction.
	 *
	 * @param id employee id of an existing resource
	 * @return its row of the view
	 */
	ResourceSituation situationOf(long id) {
		return situations.findById(id).orElseThrow();
	}

	/**
	 * Whether {@code resource_v} calls a resource Pendiente de confirmación. It only asks the database
	 * and loads no row, so a later {@link #situationOf(long)} in the same transaction reads the view
	 * again instead of a copy kept from before a change.
	 *
	 * @param id employee id
	 * @return {@code true} if its situation is Pendiente de confirmación
	 */
	boolean isPendingConfirmation(long id) {
		return situations.existsByEmployeeIdAndSituation(id, ProjectTeamService.PENDING_CONFIRMATION);
	}

}
