package com.npdinfosgroup.api.insights.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.npdinfosgroup.api.insights.dto.CategoryResources;
import com.npdinfosgroup.api.insights.dto.ClientResources;
import com.npdinfosgroup.api.insights.dto.DashboardIndicators;
import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.insights.dto.RoleResources;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.UpcomingEventResponse;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.UpcomingEventQueryService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * The figures of the Tablero: the "Recursos por cliente" chart and its four cards (SCRUM-256), and the
 * charts by status, situation and role (SCRUM-258), the «Vencimientos próximos» panel (SCRUM-260) and the
 * «Distribución por género» chart (SCRUM-110), only totals per gender. The data belongs to
 * {@code planner}, so every count comes from its services, never from its repositories.
 */
@Service
public class DashboardService {

	private static final String MESSAGE_SCOPE = "dashboard";

	private final ResourceQueryService resources;

	private final ProjectQueryService projects;

	private final UpcomingEventQueryService events;

	private final CatalogService catalogs;

	/**
	 * Creates the service.
	 *
	 * @param resources the counts of collaborators, in total and per client, status, situation, role and
	 * gender
	 * @param projects the count of active projects
	 * @param events the ends due in the next 30 days
	 * @param catalogs the statuses a filter may name
	 */
	DashboardService(ResourceQueryService resources, ProjectQueryService projects, UpcomingEventQueryService events,
			CatalogService catalogs) {
		this.resources = resources;
		this.projects = projects;
		this.events = events;
		this.catalogs = catalogs;
	}

	/**
	 * The charts and the cards, calculated on each call from the current data (CA-04). One read-only
	 * transaction, so every figure comes from the same snapshot. With filters (SCRUM-262), every figure
	 * counts only the people that match, each with its own rule; {@link ResourceCountFilter#NONE} gives the
	 * whole base.
	 *
	 * @param filters the client, status and role chosen, or {@link ResourceCountFilter#NONE}
	 * @return the indicators, the clients with collaborators, and the counts per status, situation, role
	 * and gender, and the ends due in the next 30 days, whose number is the «Vencen en 30 días» card;
	 * without collaborators, no clients, roles nor ends and every number in 0 (CA-05)
	 * @throws ValidationException if the status is unknown, or a role comes with «No especificado»
	 */
	@Transactional(readOnly = true)
	public DashboardSummaryResponse summary(ResourceCountFilter filters) {
		ResourceCountFilter filter = checked(filters);
		List<ClientResources> clients = resources.clientHeadcounts(filter)
			.stream()
			.map(client -> new ClientResources(client.id(), client.name(), client.internal(), client.resources()))
			.toList();
		List<String> internalClients = clients.stream()
			.filter(ClientResources::internal)
			.map(ClientResources::name)
			.toList();
		long activeResources = resources.countCurrent(filter);
		long withoutClientRole = resources.countCurrentWithoutClientRole(filter);
		List<UpcomingEventResponse> upcomingEnds = events.endsWithin30Days(filter);
		DashboardIndicators indicators = new DashboardIndicators(activeResources, clients.size(),
				projects.countActive(filter.clientId()), internalClients, upcomingEnds.size(), withoutClientRole,
				percentOf(withoutClientRole, activeResources));
		List<RoleResources> roles = resources.roleHeadcounts(filter)
			.stream()
			.map(role -> new RoleResources(role.id(), role.name(), role.resources()))
			.toList();
		return new DashboardSummaryResponse(indicators, clients, categories(resources.statusHeadcounts(filter)),
				categories(resources.situationHeadcounts(filter)), roles,
				categories(resources.genderHeadcounts(filter)), upcomingEnds);
	}

	/**
	 * The filters checked as in Recursos (SCRUM-262, Decision 3), with the status in upper case and a blank
	 * one as no filter. An id that does not exist is not an error: nobody matches, so every number is 0.
	 *
	 * @param filter the filters received
	 * @return the filters to count with
	 * @throws ValidationException if the status is unknown, or a role comes with «No especificado»
	 */
	private ResourceCountFilter checked(ResourceCountFilter filter) {
		String status = StringUtils.hasText(filter.status()) ? filter.status().strip().toUpperCase(Locale.ROOT) : null;
		List<FieldProblem> problems = new ArrayList<>();
		if (status != null && catalogs.findStatusId(status).isEmpty()) {
			problems.add(FieldProblem.of("status", FieldErrorCode.UNKNOWN_VALUE));
		}
		if (filter.withoutClientRole() && filter.clientRoleId() != null) {
			problems.add(FieldProblem.of("withoutClientRole", FieldErrorCode.CONFLICTING_VALUES));
		}
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, problems);
		}
		return new ResourceCountFilter(filter.clientId(), status, filter.clientRoleId(), filter.withoutClientRole());
	}

	/**
	 * The bars of a chart by status, situation or gender, in the order planner gives them.
	 *
	 * @param rows the counts from planner
	 * @return one bar per category, with its code, label and count
	 */
	private static List<CategoryResources> categories(List<CategoryHeadcountResponse> rows) {
		return rows.stream().map(row -> new CategoryResources(row.code(), row.label(), row.resources())).toList();
	}

	/**
	 * A part of a total as a whole percentage, rounded half up, so the web and future reports show the
	 * same number.
	 *
	 * @param part the part
	 * @param total the total
	 * @return the percentage, or 0 when the total is 0
	 */
	static int percentOf(long part, long total) {
		return total == 0 ? 0 : (int) Math.round(part * 100.0 / total);
	}

}
