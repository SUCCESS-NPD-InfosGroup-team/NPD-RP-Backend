package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Optional;

import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The hourly tick with a fixed clock (SCRUM-265 design, Decision 3): the month that closed is due from the
 * 1st at 06:00 Bogota, never before the first period; a failed or early report is generated again, a
 * generated one is not; a failure is recorded and losing against another run is not.
 */
class MonthlyReportRunServiceTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

	private final MonthlyReportGenerator generator = mock();

	private final MonthlyReportRepository reports = mock();

	/** Before 06:00 on the 1st, December is not due yet. */
	@Test
	void waitsUntilTheMonthIsDue() {
		assertThat(service("2027-01-01T10:59:00Z").runDue()).isEmpty();
		verify(generator, never()).generate(any());
	}

	/** From 06:00 on the 1st, December is generated. */
	@Test
	void generatesTheMonthThatClosed() {
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.empty());

		assertThat(service("2027-01-01T11:00:00Z").runDue()).contains(DECEMBER);
		verify(generator).generate(DECEMBER);
	}

	/** November is before the first period: never generated (spec Q-02). */
	@Test
	void neverGeneratesBeforeTheFirstPeriod() {
		assertThat(service("2026-12-05T11:00:00Z").runDue()).isEmpty();
		verify(generator, never()).generate(any());
	}

	/** A report generated after the close is not generated again; one generated before it is. */
	@Test
	void regeneratesOnlyAnEarlyReport() {
		MonthlyReport report = report(MonthlyReportStatus.GENERATED, Instant.parse("2027-01-01T11:00:00Z"));
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.of(report));
		assertThat(service("2027-01-02T11:00:00Z").runDue()).isEmpty();

		report.setGeneratedAt(Instant.parse("2026-12-20T15:00:00Z"));
		assertThat(service("2027-01-02T11:00:00Z").runDue()).contains(DECEMBER);
	}

	/** A failed month is generated again at the next tick, a day later as well (catch-up). */
	@Test
	void retriesAFailedMonth() {
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.of(report(MonthlyReportStatus.FAILED, null)));

		assertThat(service("2027-01-03T08:00:00Z").runDue()).contains(DECEMBER);
	}

	/** A failure is recorded, not thrown, so the tick keeps running (HU-01 CA-04). */
	@Test
	void recordsAFailure() {
		IllegalStateException failure = new IllegalStateException("boom");
		doThrow(failure).when(generator).generate(DECEMBER);
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.empty());

		assertThat(service("2027-01-01T11:00:00Z").run(DECEMBER)).isFalse();
		verify(generator).recordFailure(DECEMBER, failure);
	}

	/** Losing against another run that generated the month is not a failure (HU-01 CA-02). */
	@Test
	void ignoresAnotherRunOfTheSameMonth() {
		doThrow(new DataIntegrityViolationException("duplicate")).when(generator).generate(DECEMBER);
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.of(report(MonthlyReportStatus.GENERATED,
				Instant.parse("2027-01-01T11:00:00Z"))));

		assertThat(service("2027-01-01T11:00:00Z").run(DECEMBER)).isFalse();
		verify(generator, never()).recordFailure(eq(DECEMBER), any());
	}

	/** A constraint error that is not another run is a failure like any other. */
	@Test
	void recordsAConstraintErrorWithoutAnotherRun() {
		DataIntegrityViolationException failure = new DataIntegrityViolationException("too long");
		doThrow(failure).when(generator).generate(DECEMBER);
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.empty());
		doThrow(new IllegalStateException("down")).when(generator).recordFailure(DECEMBER, failure);

		assertThat(service("2027-01-01T11:00:00Z").run(DECEMBER)).isFalse();
		verify(generator).recordFailure(DECEMBER, failure);
	}

	private MonthlyReportRunService service(String now) {
		return new MonthlyReportRunService(generator, reports, schedule(now, "0 0 * * * *"));
	}

	private static MonthlyReportSchedule schedule(String now, String cron) {
		return new MonthlyReportSchedule(new MonthlyReportProperties(cron, LocalTime.of(6, 0), DECEMBER),
				Clock.fixed(Instant.parse(now), BOGOTA));
	}

	private static MonthlyReport report(MonthlyReportStatus status, Instant generatedAt) {
		MonthlyReport report = new MonthlyReport();
		report.setStatus(status);
		report.setGeneratedAt(generatedAt);
		return report;
	}

}
