package com.npdinfosgroup.api.history.service;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.evaluation;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.incident;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.initialRole;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.recognition;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.roleChange;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.CurrentRole;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.EvaluationTotals;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.Incidents;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.LastEvaluation;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.ProbationEvaluation;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.Recognitions;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.planner.dto.response.AssignmentResponse;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The side summary of a collaborator's history (HU-05 CA-08), calculated from the whole history.
 */
class TimelineSummaryTest {

	private static final long EMPLOYEE = 987;

	private static final LocalDate PROBATION_END = LocalDate.of(2025, 2, 2);

	private final HistoryEntryRepository repository = mock();

	private final ResourceQueryService resources = mock();

	private final ResourceResponse employee = mock();

	private TimelineQueryService service;

	/** A collaborator who is "QA Funcional", level 3, today; no entries unless a test adds them. */
	@BeforeEach
	void setUp() {
		CatalogService catalogs = mock();
		when(catalogs.names(Catalog.TALENT_REVIEWS)).thenReturn(Map.of(1L, "Futuro prometedor", 2L, "Futuro líder"));
		service = new TimelineQueryService(repository, resources, catalogs, new TimelineMapper(),
				Clock.systemDefaultZone());
		AssignmentResponse assignment = mock();
		when(assignment.clientRole()).thenReturn(new IdName(5, "QA Funcional"));
		when(resources.get(EMPLOYEE)).thenReturn(employee);
		when(employee.probationEndDate()).thenReturn(PROBATION_END);
		when(employee.level()).thenReturn((short) 3);
		when(employee.assignment()).thenReturn(assignment);
		givenHistory();
	}

	/** Without entries: probation pending until day 90, no last evaluation, totals at 0. */
	@Test
	void summarizesAnEmptyHistory() {
		TimelineSummaryResponse summary = service.findSummary(EMPLOYEE);

		assertThat(summary.probationEvaluation()).isEqualTo(new ProbationEvaluation(false, PROBATION_END, null, null));
		assertThat(summary.lastEvaluation()).isNull();
		assertThat(summary.evaluations()).isEqualTo(new EvaluationTotals(0, 0, 0));
		assertThat(summary.recognitions()).isEqualTo(new Recognitions(0, null));
		assertThat(summary.incidents()).isEqualTo(new Incidents(0, null, null));
		assertThat(summary.currentRole()).isEqualTo(new CurrentRole("QA Funcional", (short) 3, null, null, null));
	}

	/** The mockup's history: every part of the panel comes from the latest entry of its kind. */
	@Test
	void summarizesAFullHistory() {
		givenHistory(evaluation(EMPLOYEE, LocalDate.of(2026, 8, 14), EvaluationKind.ADDITIONAL, (short) 2, 4),
				recognition(EMPLOYEE, LocalDate.of(2026, 6, 20)), roleChange(EMPLOYEE, LocalDate.of(2026, 3, 2), 2, 3),
				incident(EMPLOYEE, LocalDate.of(2026, 2, 10), IncidentSeverity.MEDIUM),
				evaluation(EMPLOYEE, LocalDate.of(2025, 11, 14), EvaluationKind.ADDITIONAL, (short) 2, 5),
				recognition(EMPLOYEE, LocalDate.of(2025, 9, 5)),
				evaluation(EMPLOYEE, LocalDate.of(2025, 1, 28), EvaluationKind.PROBATION, (short) 1, 3),
				initialRole(EMPLOYEE, LocalDate.of(2024, 11, 4), 2));

		TimelineSummaryResponse summary = service.findSummary(EMPLOYEE);

		assertThat(summary.probationEvaluation()).isEqualTo(new ProbationEvaluation(true, PROBATION_END,
				LocalDate.of(2025, 1, 28), new IdName(1, "Futuro prometedor")));
		assertThat(summary.lastEvaluation()).isEqualTo(new LastEvaluation(LocalDate.of(2026, 8, 14),
				EvaluationKind.ADDITIONAL, new IdName(2, "Futuro líder"), 4));
		assertThat(summary.evaluations()).isEqualTo(new EvaluationTotals(3, 1, 2));
		assertThat(summary.recognitions()).isEqualTo(new Recognitions(2, LocalDate.of(2026, 6, 20)));
		assertThat(summary.incidents()).isEqualTo(new Incidents(1, LocalDate.of(2026, 2, 10), IncidentSeverity.MEDIUM));
		assertThat(summary.currentRole()).isEqualTo(
				new CurrentRole("QA Funcional", (short) 3, LocalDate.of(2026, 3, 2), "QA Funcional", (short) 2));
	}

	/** Only the role at hire: "since" is the hire date, with nothing before it. */
	@Test
	void summarizesTheInitialRoleOnly() {
		givenHistory(initialRole(EMPLOYEE, LocalDate.of(2024, 11, 4), 3));

		assertThat(service.findSummary(EMPLOYEE).currentRole())
			.isEqualTo(new CurrentRole("QA Funcional", (short) 3, LocalDate.of(2024, 11, 4), null, null));
	}

	/** A collaborator without project has no role at the client. */
	@Test
	void leavesTheRoleEmptyWithoutProject() {
		when(employee.assignment()).thenReturn(null);

		assertThat(service.findSummary(EMPLOYEE).currentRole().role()).isNull();
	}

	/** An unknown collaborator is the planner's 404, and the history is not read. */
	@Test
	void propagatesAnUnknownEmployee() {
		when(resources.get(1)).thenThrow(new NotFoundException(1L));

		assertThatThrownBy(() -> service.findSummary(1)).isInstanceOf(NotFoundException.class);
		verifyNoInteractions(repository);
	}

	private void givenHistory(HistoryEntry... newestFirst) {
		long id = newestFirst.length;
		for (HistoryEntry entry : newestFirst) {
			withId(id--, entry);
		}
		when(repository.findByEmployeeIdOrderByEventDateDescIdDesc(EMPLOYEE)).thenReturn(List.of(newestFirst));
	}

}
