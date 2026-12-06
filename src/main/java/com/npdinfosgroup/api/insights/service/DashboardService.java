package com.npdinfosgroup.api.insights.service;

import java.util.List;

import com.npdinfosgroup.api.insights.dto.ClientResources;
import com.npdinfosgroup.api.insights.dto.DashboardIndicators;
import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.UpcomingEventQueryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The figures of the Tablero (SCRUM-256): the "Recursos por cliente" chart and its four cards. The data
 * belongs to {@code planner}, so every count comes from its services, never from its repositories.
 */
@Service
public class DashboardService {

	private final ResourceQueryService resources;

	private final ProjectQueryService projects;

	private final UpcomingEventQueryService events;

	/**
	 * Creates the service.
	 *
	 * @param resources the counts of collaborators, per client and in total
	 * @param projects the count of active projects
	 * @param events the count of the ends due in the next 30 days
	 */
	DashboardService(ResourceQueryService resources, ProjectQueryService projects, UpcomingEventQueryService events) {
		this.resources = resources;
		this.projects = projects;
		this.events = events;
	}

	/**
	 * The chart and the cards, calculated on each call from the current data (CA-04). One read-only
	 * transaction, so every figure comes from the same snapshot.
	 *
	 * @return the indicators and the clients with collaborators; without collaborators, no clients and
	 * every number in 0 (CA-05)
	 */
	@Transactional(readOnly = true)
	public DashboardSummaryResponse summary() {
		List<ClientResources> clients = resources.clientHeadcounts()
			.stream()
			.map(client -> new ClientResources(client.id(), client.name(), client.internal(), client.resources()))
			.toList();
		List<String> internalClients = clients.stream()
			.filter(ClientResources::internal)
			.map(ClientResources::name)
			.toList();
		long activeResources = resources.countCurrent();
		long withoutClientRole = resources.countCurrentWithoutClientRole();
		DashboardIndicators indicators = new DashboardIndicators(activeResources, clients.size(), projects.countActive(),
				internalClients, events.countEndsWithin30Days(), withoutClientRole,
				percentOf(withoutClientRole, activeResources));
		return new DashboardSummaryResponse(indicators, clients);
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
