package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMember;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMemberRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The rules of one monthly report without a database (SCRUM-265 design, Decisions 1 and 2): hires against the
 * previous list, none in the first report, the date of a hire, the departures left out, an empty month and a
 * recorded failure.
 */
class MonthlyReportGeneratorTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);

	private static final Instant NOW = Instant.parse("2026-10-01T11:00:00Z");

	private final MonthlyReportRepository reports = mock();

	private final MonthlyReportMemberRepository members = mock();

	private final MonthlyReportMovementRepository movements = mock();

	private final ResourceQueryService resources = mock();

	private final MonthlyDepartureFinder departures = mock();

	private final MonthlyReportGenerator generator = new MonthlyReportGenerator(reports, members, movements, resources,
			departures, Clock.fixed(NOW, BOGOTA));

	/** No report yet for September, and saving gives it id 9. */
	@BeforeEach
	void emptyMonth() {
		when(reports.findByPeriod(SEPTEMBER.atDay(1))).thenReturn(Optional.empty());
		when(reports.saveAndFlush(any())).thenAnswer(call -> {
			MonthlyReport report = call.getArgument(0);
			report.setId(9L);
			return report;
		});
		when(departures.find(SEPTEMBER)).thenReturn(List.of());
	}

	/**
	 * Against August's list, the new person is a hire dated on the start of the assignment if it is in
	 * September, otherwise on the 1st; the person already counted is not a hire.
	 */
	@Test
	void findsTheHiresAgainstThePreviousReport() {
		previousReportWith(1L);
		when(resources.monthlyRoster()).thenReturn(List.of(person(1, LocalDate.of(2025, 1, 6)),
				person(2, LocalDate.of(2026, 9, 7)), person(3, LocalDate.of(2026, 8, 30))));

		generator.generate(SEPTEMBER);

		MonthlyReport report = savedReport();
		assertThat(report.getStatus()).isEqualTo(MonthlyReportStatus.GENERATED);
		assertThat(report.isFirstReport()).isFalse();
		assertThat(report.getTotal()).isEqualTo(3);
		assertThat(report.getHireCount()).isEqualTo(2);
		assertThat(report.getDepartureCount()).isZero();
		assertThat(report.getGeneratedAt()).isEqualTo(NOW);
		assertThat(report.getAttempts()).isEqualTo(1);
		assertThat(savedMovements()).extracting(MonthlyReportMovement::getEmployeeId, MonthlyReportMovement::getMovementDate,
				MonthlyReportMovement::getReason, MonthlyReportMovement::getReportId)
			.containsExactly(tuple(2L, LocalDate.of(2026, 9, 7), MovementReason.NEW_IN_REPORT, 9L),
					tuple(3L, LocalDate.of(2026, 9, 1), MovementReason.NEW_IN_REPORT, 9L));
		assertThat(savedMembers()).extracting(MonthlyReportMember::getEmployeeId).containsExactly(1L, 2L, 3L);
	}

	/** The first report has no list to compare with: no hires (HU-01 CA-05). */
	@Test
	void hasNoHiresInTheFirstReport() {
		when(reports.findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(any(), eq(MonthlyReportStatus.GENERATED)))
			.thenReturn(Optional.empty());
		when(resources.monthlyRoster()).thenReturn(List.of(person(1, null)));

		generator.generate(SEPTEMBER);

		assertThat(savedReport().isFirstReport()).isTrue();
		assertThat(savedReport().getHireCount()).isZero();
		assertThat(savedMovements()).isEmpty();
	}

	/** The departures of the month are counted and saved with the hires, on the report. */
	@Test
	void savesTheDeparturesOfTheMonth() {
		previousReportWith();
		when(resources.monthlyRoster()).thenReturn(List.of());
		MonthlyReportMovement departure = new MonthlyReportMovement();
		departure.setType(MovementType.DEPARTURE);
		when(departures.find(SEPTEMBER)).thenReturn(List.of(departure));

		generator.generate(SEPTEMBER);

		assertThat(savedReport().getDepartureCount()).isEqualTo(1);
		assertThat(savedMovements()).singleElement().extracting(MonthlyReportMovement::getReportId).isEqualTo(9L);
	}

	/** A month without movements is a generated report with both counts in 0 (HU-01 CA-03). */
	@Test
	void generatesAMonthWithoutMovements() {
		previousReportWith(1L);
		when(resources.monthlyRoster()).thenReturn(List.of(person(1, null)));

		generator.generate(SEPTEMBER);

		assertThat(savedReport()).extracting(MonthlyReport::getHireCount, MonthlyReport::getDepartureCount,
				MonthlyReport::getTotal).containsExactly(0, 0, 1);
	}

	/** A retry replaces the rows of the failed attempt and clears its failure. */
	@Test
	void replacesAnEarlierAttempt() {
		MonthlyReport failed = new MonthlyReport();
		failed.setId(9L);
		failed.setPeriod(SEPTEMBER.atDay(1));
		failed.setStatus(MonthlyReportStatus.FAILED);
		failed.setAttempts(2);
		failed.setFailureReason("boom");
		when(reports.findByPeriod(SEPTEMBER.atDay(1))).thenReturn(Optional.of(failed));
		previousReportWith();
		when(resources.monthlyRoster()).thenReturn(List.of());

		generator.generate(SEPTEMBER);

		verify(members).deleteByReportId(9L);
		verify(movements).deleteByReportId(9L);
		assertThat(savedReport()).extracting(MonthlyReport::getAttempts, MonthlyReport::getFailureReason,
				MonthlyReport::getStatus).containsExactly(3, null, MonthlyReportStatus.GENERATED);
	}

	/** A failure is recorded with its reason and the attempt counted (HU-01 CA-04). */
	@Test
	void recordsAFailure() {
		generator.recordFailure(SEPTEMBER, new IllegalStateException("database down"));

		ArgumentCaptor<MonthlyReport> saved = ArgumentCaptor.forClass(MonthlyReport.class);
		verify(reports).save(saved.capture());
		assertThat(saved.getValue()).extracting(MonthlyReport::getPeriod, MonthlyReport::getStatus,
				MonthlyReport::getAttempts, MonthlyReport::getLastAttemptAt, MonthlyReport::getFailureReason)
			.containsExactly(SEPTEMBER.atDay(1), MonthlyReportStatus.FAILED, 1, NOW,
					"java.lang.IllegalStateException: database down");
	}

	/** A report generated before the close keeps its figures when its regeneration fails. */
	@Test
	void keepsAGeneratedReportWhenItsRetryFails() {
		MonthlyReport early = new MonthlyReport();
		early.setPeriod(SEPTEMBER.atDay(1));
		early.setStatus(MonthlyReportStatus.GENERATED);
		when(reports.findByPeriod(SEPTEMBER.atDay(1))).thenReturn(Optional.of(early));

		generator.recordFailure(SEPTEMBER, new IllegalStateException("x".repeat(3000)));

		assertThat(early.getStatus()).isEqualTo(MonthlyReportStatus.GENERATED);
		assertThat(early.getFailureReason()).hasSize(2000);
	}

	private void previousReportWith(Long... employeeIds) {
		MonthlyReport august = new MonthlyReport();
		august.setId(8L);
		when(reports.findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(SEPTEMBER.atDay(1), MonthlyReportStatus.GENERATED))
			.thenReturn(Optional.of(august));
		when(members.findEmployeeIds(8L)).thenReturn(List.of(employeeIds));
	}

	private static RosterPerson person(long id, LocalDate assignmentStart) {
		return new RosterPerson(id, String.valueOf(id), "Persona " + id, "ACME", "Portal", "Lead", assignmentStart, false);
	}

	private MonthlyReport savedReport() {
		ArgumentCaptor<MonthlyReport> saved = ArgumentCaptor.forClass(MonthlyReport.class);
		verify(reports).saveAndFlush(saved.capture());
		return saved.getValue();
	}

	@SuppressWarnings("unchecked")
	private List<MonthlyReportMovement> savedMovements() {
		ArgumentCaptor<List<MonthlyReportMovement>> saved = ArgumentCaptor.forClass(List.class);
		verify(movements).saveAll(saved.capture());
		return saved.getValue();
	}

	@SuppressWarnings("unchecked")
	private List<MonthlyReportMember> savedMembers() {
		ArgumentCaptor<List<MonthlyReportMember>> saved = ArgumentCaptor.forClass(List.class);
		verify(members).saveAll(saved.capture());
		return saved.getValue();
	}

}
