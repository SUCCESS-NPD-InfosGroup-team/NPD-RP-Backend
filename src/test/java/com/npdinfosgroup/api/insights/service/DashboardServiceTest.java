package com.npdinfosgroup.api.insights.service;

import static com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.insights.dto.CategoryResources;
import com.npdinfosgroup.api.insights.dto.ClientResources;
import com.npdinfosgroup.api.insights.dto.DashboardIndicators;
import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.insights.dto.RoleResources;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.request.UpcomingEventType;
import com.npdinfosgroup.api.planner.dto.response.EventNoticeResponse;
import com.npdinfosgroup.api.planner.dto.response.RoleHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.UpcomingEventResponse;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.UpcomingEventQueryService;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.Test;

/**
 * The figures of the Tablero (SCRUM-256, SCRUM-258) without a database, with the planner counts mocked:
 * the cards, the internal clients, the rounding of the percentage, the charts by status, situation, role
 * and gender (SCRUM-110), the upcoming ends with the card that counts them, and the answer without collaborators.
 */
class DashboardServiceTest {

	private final ResourceQueryService resources = mock();

	private final ProjectQueryService projects = mock();

	private final UpcomingEventQueryService events = mock();

	private final CatalogService catalogs = mock();

	private final DashboardService service = new DashboardService(resources, projects, events, catalogs);

	/** The mockup figures: every card and every client, in the order planner gives them. */
	@Test
	void buildsTheCardsAndTheChart() {
		when(resources.clientHeadcounts(NONE)).thenReturn(List.of(new ClientHeadcountResponse(4, "BLADEX", false, 24),
				new ClientHeadcountResponse(1, "NPD-ADMINISTRACION", true, 9),
				new ClientHeadcountResponse(7, "TIGO", false, 9)));
		when(resources.countCurrent(NONE)).thenReturn(161L);
		when(resources.countCurrentWithoutClientRole(NONE)).thenReturn(46L);
		when(projects.countActive(null)).thenReturn(30L);
		when(events.endsWithin30Days(NONE)).thenReturn(List.of(end("PROBATION_END-41", 11), end("CONTRACT_END-22", 24)));

		DashboardSummaryResponse summary = service.summary(NONE);

		assertThat(summary.indicators())
			.isEqualTo(new DashboardIndicators(161, 3, 30, List.of("NPD-ADMINISTRACION"), 2, 46, 29));
		assertThat(summary.upcomingEnds()).extracting(UpcomingEventResponse::id)
			.containsExactly("PROBATION_END-41", "CONTRACT_END-22");
		assertThat(summary.clients()).containsExactly(new ClientResources(4, "BLADEX", false, 24),
				new ClientResources(1, "NPD-ADMINISTRACION", true, 9), new ClientResources(7, "TIGO", false, 9));
	}

	/** CA-05: without collaborators, no clients and every number in 0, with no division by zero. */
	@Test
	void answersWithZerosWithoutCollaborators() {
		when(resources.clientHeadcounts(NONE)).thenReturn(List.of());

		DashboardSummaryResponse summary = service.summary(NONE);

		assertThat(summary.indicators()).isEqualTo(new DashboardIndicators(0, 0, 0, List.of(), 0, 0, 0));
		assertThat(summary.clients()).isEmpty();
		assertThat(summary.roles()).isEmpty();
		assertThat(summary.upcomingEnds()).isEmpty();
	}

	/** The bars by status, situation and role keep what planner gives: code, label, count and order. */
	@Test
	void buildsTheChartsByStatusSituationAndRole() {
		when(resources.statusHeadcounts(NONE)).thenReturn(List.of(new CategoryHeadcountResponse("ACTIVO", "Activo", 160),
				new CategoryHeadcountResponse("BAJA", "Baja", 1)));
		when(resources.situationHeadcounts(NONE))
			.thenReturn(List.of(new CategoryHeadcountResponse("LIDER_NPD", "Líder NPD", 1)));
		when(resources.roleHeadcounts(NONE)).thenReturn(List.of(new RoleHeadcountResponse(3, "QA Funcional", 72),
				new RoleHeadcountResponse(5, "QA Automatizador", 20)));

		DashboardSummaryResponse summary = service.summary(NONE);

		assertThat(summary.statuses()).containsExactly(new CategoryResources("ACTIVO", "Activo", 160),
				new CategoryResources("BAJA", "Baja", 1));
		assertThat(summary.situations()).containsExactly(new CategoryResources("LIDER_NPD", "Líder NPD", 1));
		assertThat(summary.roles()).containsExactly(new RoleResources(3, "QA Funcional", 72),
				new RoleResources(5, "QA Automatizador", 20));
	}

	/** SCRUM-110: the gender chart keeps what planner gives, «No especificado» included, and only totals. */
	@Test
	void buildsTheGenderChart() {
		when(resources.genderHeadcounts(NONE)).thenReturn(List.of(new CategoryHeadcountResponse("F", "Femenino", 70),
				new CategoryHeadcountResponse("M", "Masculino", 88),
				new CategoryHeadcountResponse("NO_ESPECIFICADO", "No especificado", 3)));

		assertThat(service.summary(NONE).genders()).containsExactly(new CategoryResources("F", "Femenino", 70),
				new CategoryResources("M", "Masculino", 88),
				new CategoryResources("NO_ESPECIFICADO", "No especificado", 3));
	}

	/**
	 * SCRUM-262: the filter, with the status in upper case, reaches every planner count; the projects only
	 * get the client.
	 */
	@Test
	void passesTheFilterToEveryCount() {
		ResourceCountFilter filter = new ResourceCountFilter(4L, "LICENCIA", 3L, false);
		when(catalogs.findStatusId("LICENCIA")).thenReturn(Optional.of((short) 2));
		when(resources.countCurrent(filter)).thenReturn(5L);
		when(projects.countActive(4L)).thenReturn(2L);

		DashboardSummaryResponse summary = service.summary(new ResourceCountFilter(4L, " licencia ", 3L, false));

		assertThat(summary.indicators().activeResources()).isEqualTo(5);
		assertThat(summary.indicators().activeProjects()).isEqualTo(2);
		verify(resources).clientHeadcounts(filter);
		verify(resources).countCurrentWithoutClientRole(filter);
		verify(resources).statusHeadcounts(filter);
		verify(resources).situationHeadcounts(filter);
		verify(resources).roleHeadcounts(filter);
		verify(resources).genderHeadcounts(filter);
		verify(events).endsWithin30Days(filter);
	}

	/** A blank status is no filter. */
	@Test
	void ignoresABlankStatus() {
		service.summary(new ResourceCountFilter(null, " ", null, true));

		verify(resources).countCurrent(new ResourceCountFilter(null, null, null, true));
		verifyNoInteractions(catalogs);
	}

	/** Decision 3: an unknown status and a role with «No especificado» are both reported, before any count. */
	@Test
	void rejectsAnUnknownStatusAndARoleWithoutRole() {
		when(catalogs.findStatusId("PAUSA")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.summary(new ResourceCountFilter(null, "pausa", 3L, true)))
			.isInstanceOfSatisfying(ValidationException.class, error -> assertThat(error.getProblems())
				.extracting(FieldProblem::field)
				.containsExactly("status", "withoutClientRole"));
		verifyNoInteractions(resources, projects, events);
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

	private static UpcomingEventResponse end(String id, long daysRemaining) {
		return new UpcomingEventResponse(id, UpcomingEventType.valueOf(id.substring(0, id.indexOf('-'))), null,
				daysRemaining, null, 1, null, null, null, EventNoticeResponse.none());
	}

}
