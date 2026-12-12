package com.npdinfosgroup.api.reports.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.history.dto.response.ProjectExit;
import com.npdinfosgroup.api.history.service.AuditQueryService;
import com.npdinfosgroup.api.planner.dto.response.ClientResponse;
import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import com.npdinfosgroup.api.planner.service.ClientQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import org.springframework.stereotype.Component;

/**
 * The departures of a month ({@code docs/specs/SCRUM-265/design.md}, Decision 1): every exit from a project
 * the audit log recorded in the month, except the NPD leads (never Sin proyecto) and the exits from an
 * inactive client (the imported «No especificado»: the person was already Sin proyecto).
 */
@Component
class MonthlyDepartureFinder {

	private final AuditQueryService audit;

	private final ResourceQueryService resources;

	private final ClientQueryService clients;

	private final Clock clock;

	/**
	 * Creates the finder.
	 *
	 * @param audit the exits from a project
	 * @param resources who the people were
	 * @param clients the inactive clients
	 * @param clock the application clock, whose zone gives the borders of the month
	 */
	MonthlyDepartureFinder(AuditQueryService audit, ResourceQueryService resources, ClientQueryService clients,
			Clock clock) {
		this.audit = audit;
		this.resources = resources;
		this.clients = clients;
		this.clock = clock;
	}

	/**
	 * The departures of a month, as rows of its table, oldest first. A Baja has the reason
	 * {@link MovementReason#TERMINATED} with its termination reason; any other exit is
	 * {@link MovementReason#REMOVED_FROM_PROJECT}.
	 *
	 * @param month the month, in America/Bogota
	 * @return the rows, without their report
	 */
	List<MonthlyReportMovement> find(YearMonth month) {
		ZoneId zone = clock.getZone();
		List<ProjectExit> exits = audit.projectExits(month.atDay(1).atStartOfDay(zone).toInstant(),
				month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant());
		if (exits.isEmpty()) {
			return List.of();
		}
		Set<String> inactiveClients = clients.list(false).items().stream().map(ClientResponse::name)
			.collect(Collectors.toSet());
		Map<Long, RosterPerson> people = resources.findPeople(exits.stream().map(ProjectExit::employeeId).toList())
			.stream()
			.collect(Collectors.toMap(RosterPerson::id, Function.identity()));
		List<MonthlyReportMovement> rows = new ArrayList<>();
		for (ProjectExit exit : exits) {
			RosterPerson person = people.get(exit.employeeId());
			if (person == null || person.npdLead() || inactiveClients.contains(exit.client())) {
				continue;
			}
			rows.add(departure(exit, person, zone));
		}
		return rows;
	}

	private static MonthlyReportMovement departure(ProjectExit exit, RosterPerson person, ZoneId zone) {
		boolean terminated = exit.terminationReason() != null;
		MonthlyReportMovement row = new MonthlyReportMovement();
		row.setType(MovementType.DEPARTURE);
		row.setReason(terminated ? MovementReason.TERMINATED : MovementReason.REMOVED_FROM_PROJECT);
		row.setTerminationReason(exit.terminationReason());
		row.setMovementDate(LocalDate.ofInstant(exit.occurredAt(), zone));
		row.setEmployeeId(person.id());
		row.setEmployeeNumber(person.employeeNumber());
		row.setFullName(person.name());
		row.setClientName(exit.client());
		row.setProjectName(exit.project());
		row.setNpdLeadName(exit.npdLead());
		return row;
	}

}
