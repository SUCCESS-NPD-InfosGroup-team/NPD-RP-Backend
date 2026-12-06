package com.npdinfosgroup.api.insights.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.npdinfosgroup.api.insights.dto.ClientResources;
import com.npdinfosgroup.api.insights.dto.DashboardIndicators;
import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.UpcomingEventQueryService;
import org.junit.jupiter.api.Test;

/**
 * The figures of the Tablero (SCRUM-256) without a database, with the planner counts mocked: the cards,
 * the internal clients, the rounding of the percentage and the answer without collaborators.
 */
class DashboardServiceTest {

	private final ResourceQueryService resources = mock();

	private final ProjectQueryService projects = mock();

	private final UpcomingEventQueryService events = mock();

	private final DashboardService service = new DashboardService(resources, projects, events);

	/** The mockup figures: every card and every client, in the order planner gives them. */
	@Test
	void buildsTheCardsAndTheChart() {
		when(resources.clientHeadcounts()).thenReturn(List.of(new ClientHeadcountResponse(4, "BLADEX", false, 24),
				new ClientHeadcountResponse(1, "NPD-ADMINISTRACION", true, 9),
				new ClientHeadcountResponse(7, "TIGO", false, 9)));
		when(resources.countCurrent()).thenReturn(161L);
		when(resources.countCurrentWithoutClientRole()).thenReturn(46L);
		when(projects.countActive()).thenReturn(30L);
		when(events.countEndsWithin30Days()).thenReturn(5L);

		DashboardSummaryResponse summary = service.summary();

		assertThat(summary.indicators())
			.isEqualTo(new DashboardIndicators(161, 3, 30, List.of("NPD-ADMINISTRACION"), 5, 46, 29));
		assertThat(summary.clients()).containsExactly(new ClientResources(4, "BLADEX", false, 24),
				new ClientResources(1, "NPD-ADMINISTRACION", true, 9), new ClientResources(7, "TIGO", false, 9));
	}

	/** CA-05: without collaborators, no clients and every number in 0, with no division by zero. */
	@Test
	void answersWithZerosWithoutCollaborators() {
		when(resources.clientHeadcounts()).thenReturn(List.of());

		DashboardSummaryResponse summary = service.summary();

		assertThat(summary.indicators()).isEqualTo(new DashboardIndicators(0, 0, 0, List.of(), 0, 0, 0));
		assertThat(summary.clients()).isEmpty();
	}

	/** The percentage is a whole number, rounded half up. */
	@Test
	void roundsThePercentageHalfUp() {
		assertThat(DashboardService.percentOf(46, 161)).isEqualTo(29);
		assertThat(DashboardService.percentOf(1, 8)).isEqualTo(13);
		assertThat(DashboardService.percentOf(1, 3)).isEqualTo(33);
		assertThat(DashboardService.percentOf(5, 5)).isEqualTo(100);
		assertThat(DashboardService.percentOf(0, 0)).isZero();
	}

}
