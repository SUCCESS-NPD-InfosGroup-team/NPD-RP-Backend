package com.npdinfosgroup.api.history.service;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.evaluation;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.recognition;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.history.dto.request.TimelineCriteria;
import com.npdinfosgroup.api.history.dto.response.DateRange;
import com.npdinfosgroup.api.history.dto.response.TimelineCounts;
import com.npdinfosgroup.api.history.dto.response.TimelineResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.query.TypeCount;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.shared.dto.PageInfo;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.Specification;

/**
 * The timeline of a collaborator (HU-05 CA-01 to CA-04, CA-07): the range and its defaults, the page and
 * the counts. The queries themselves are covered by {@code HistoryEntryRepositoryTest}.
 */
class TimelineQueryServiceTest {

	private static final long EMPLOYEE = 987;

	private static final LocalDate HIRED = LocalDate.of(2024, 11, 4);

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

	private static final TimelineCriteria NO_FILTERS = new TimelineCriteria(null, null, null);

	private final HistoryEntryRepository repository = mock();

	private final ResourceQueryService resources = mock();

	private final CatalogService catalogs = mock();

	private final ResourceResponse employee = mock();

	private TimelineQueryService service;

	/** A collaborator hired on 4 Nov 2024; today is 3 Dec 2026 in Bogotá; no entries unless a test adds them. */
	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZoneId.of("America/Bogota")).toInstant(),
				ZoneId.of("America/Bogota"));
		service = new TimelineQueryService(repository, resources, catalogs, new TimelineMapper(), clock);
		when(resources.get(EMPLOYEE)).thenReturn(employee);
		when(employee.hireDate()).thenReturn(HIRED);
		when(catalogs.names(Catalog.TALENT_REVIEWS)).thenReturn(Map.of(1L, "Futuro prometedor"));
		givenPage(List.of());
		when(repository.countByType(anyLong(), any(), any())).thenReturn(List.of());
	}

	/** Without dates, the range goes from the hire date to today. */
	@Test
	void defaultsTheRangeToHireDateThroughToday() {
		TimelineResponse timeline = service.findTimeline(EMPLOYEE, NO_FILTERS, PageRequest.of(0, 25));

		assertThat(timeline.range()).isEqualTo(new DateRange(HIRED, TODAY));
	}

	/** Dates sent by the frontend are kept, and the counts use them. */
	@Test
	void keepsTheGivenRange() {
		LocalDate from = LocalDate.of(2026, 1, 1);
		LocalDate to = LocalDate.of(2026, 6, 30);
		when(repository.countByType(EMPLOYEE, from, to))
			.thenReturn(List.of(new TypeCount(HistoryEntryType.RECOGNITION, 2)));

		TimelineResponse timeline = service.findTimeline(EMPLOYEE, new TimelineCriteria(null, from, to),
				PageRequest.of(0, 25));

		assertThat(timeline.range()).isEqualTo(new DateRange(from, to));
		assertThat(timeline.counts().recognition()).isEqualTo(2);
	}

	/** A hire still to come: without dates the range is that day, not an error. */
	@Test
	void endsOnTheHireDateWhenItIsAfterToday() {
		LocalDate hired = TODAY.plusDays(7);
		when(employee.hireDate()).thenReturn(hired);

		assertThat(service.findTimeline(EMPLOYEE, NO_FILTERS, PageRequest.of(0, 25)).range())
			.isEqualTo(new DateRange(hired, hired));
	}

	/** "Hasta" before "Desde" is a field error on {@code to}, and nothing is read. */
	@Test
	void rejectsAnEndBeforeTheStart() {
		TimelineCriteria reversed = new TimelineCriteria(null, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 31));

		assertThatThrownBy(() -> service.findTimeline(EMPLOYEE, reversed, PageRequest.of(0, 25)))
			.isInstanceOfSatisfying(ValidationException.class, error -> {
				assertThat(error.getScope()).isEqualTo("timeline");
				assertThat(error.getProblems()).singleElement().satisfies(problem -> {
					assertThat(problem.field()).isEqualTo("to");
					assertThat(problem.code()).isEqualTo(FieldErrorCode.CONFLICTING_VALUES);
				});
			});
	}

	/** An unknown collaborator is the planner's 404, and the history is not read. */
	@Test
	void propagatesAnUnknownEmployee() {
		when(resources.get(1)).thenThrow(new NotFoundException(1L));

		assertThatThrownBy(() -> service.findTimeline(1, NO_FILTERS, PageRequest.of(0, 25)))
			.isInstanceOf(NotFoundException.class);
		verifyNoInteractions(repository);
	}

	/** Each type gets its count, 0 when absent, and "Todos" is their sum. */
	@Test
	void countsEveryTypeAndTheTotal() {
		when(repository.countByType(EMPLOYEE, HIRED, TODAY)).thenReturn(
				List.of(new TypeCount(HistoryEntryType.EVALUATION, 3), new TypeCount(HistoryEntryType.ROLE_CHANGE, 2)));

		assertThat(service.findTimeline(EMPLOYEE, NO_FILTERS, PageRequest.of(0, 25)).counts())
			.isEqualTo(new TimelineCounts(5, 3, 0, 0, 2));
	}

	/** No entries: an empty page and every count at 0 (CA-04). */
	@Test
	void answersAnEmptyHistory() {
		TimelineResponse timeline = service.findTimeline(EMPLOYEE, NO_FILTERS, PageRequest.of(0, 25));

		assertThat(timeline.items()).isEmpty();
		assertThat(timeline.counts()).isEqualTo(new TimelineCounts(0, 0, 0, 0, 0));
	}

	/** The page is mapped with the Talent Review names, and the sort of the request is replaced. */
	@Test
	void mapsThePageInTimelineOrder() {
		givenPage(List.of(withId(2, evaluation(EMPLOYEE, TODAY, EvaluationKind.ADDITIONAL, (short) 1, 4)),
				withId(1, recognition(EMPLOYEE, HIRED))));

		TimelineResponse timeline = service.findTimeline(EMPLOYEE, NO_FILTERS,
				PageRequest.of(1, 2, Sort.by("title")));

		assertThat(timeline.items()).extracting(item -> item.type())
			.containsExactly(HistoryEntryType.EVALUATION, HistoryEntryType.RECOGNITION);
		assertThat(timeline.items().getFirst().evaluation().talentReview().name()).isEqualTo("Futuro prometedor");
		assertThat(timeline.page()).isEqualTo(new PageInfo(1, 2, 4, 2));
		ArgumentCaptor<Pageable> request = ArgumentCaptor.captor();
		verify(repository).findAll(any(Specification.class), request.capture());
		assertThat(request.getValue().getSort())
			.isEqualTo(Sort.by(Order.desc("eventDate"), Order.desc("id")));
	}

	@SuppressWarnings("unchecked")
	private void givenPage(List<HistoryEntry> entries) {
		when(repository.findAll(any(Specification.class), any(Pageable.class))).thenAnswer(call -> {
			Pageable request = call.getArgument(1);
			return new PageImpl<>(entries, request, entries.isEmpty() ? 0 : request.getPageSize() * 2L);
		});
	}

}
