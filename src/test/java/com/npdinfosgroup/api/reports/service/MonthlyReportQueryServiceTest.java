package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.reports.dto.response.MonthlyReportDetailResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportState;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportSummaryResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlySeriesPoint;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import com.npdinfosgroup.api.shared.dto.PageResponse;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

/**
 * What the «Reporte mensual» tab reads (SCRUM-265 design, API), with a fixed clock on 11 Mar 2027 and the
 * first period in Dec 2026: the months of the selector and their status, the 12-month series with gaps and
 * the months out of range.
 */
class MonthlyReportQueryServiceTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

	private static final YearMonth JANUARY = YearMonth.of(2027, 1);

	private static final YearMonth FEBRUARY = YearMonth.of(2027, 2);

	private static final YearMonth MARCH = YearMonth.of(2027, 3);

	private final MonthlyReportRepository reports = mock();

	private final MonthlyReportQueryService service = new MonthlyReportQueryService(reports,
			new MonthlyReportSchedule(new MonthlyReportProperties("0 0 * * * *", LocalTime.of(6, 0), DECEMBER),
					Clock.fixed(Instant.parse("2027-03-11T15:20:00Z"), BOGOTA)));

	/** December generated (the first report), January failed, February missing, March open. */
	@BeforeEach
	void reports() {
		MonthlyReport december = generated(DECEMBER, 5, 0, 1);
		december.setFirstReport(true);
		MonthlyReport january = new MonthlyReport();
		january.setPeriod(JANUARY.atDay(1));
		january.setStatus(MonthlyReportStatus.FAILED);
		when(reports.findFirstByOrderByPeriodAsc()).thenReturn(Optional.of(december));
		when(reports.findByPeriodBetweenOrderByPeriodAsc(any(), any())).thenReturn(List.of(december, january));
		when(reports.findByPeriod(any())).thenReturn(Optional.empty());
		when(reports.findByPeriod(DECEMBER.atDay(1))).thenReturn(Optional.of(december));
		when(reports.findByPeriod(JANUARY.atDay(1))).thenReturn(Optional.of(january));
	}

	/**
	 * The selector goes from March back to December. A missed February is retried at the next tick, a failed
	 * January too, and the open March is generated on the 1st of April at 06:00.
	 */
	@Test
	void listsTheMonthsNewestFirst() {
		PageResponse<MonthlyReportSummaryResponse> page = service.months(PageRequest.of(0, 12));

		assertThat(page.page().totalElements()).isEqualTo(4);
		assertThat(page.page().totalPages()).isEqualTo(1);
		assertThat(page.items()).extracting(MonthlyReportSummaryResponse::period, MonthlyReportSummaryResponse::status)
			.containsExactly(tuple("2027-03", MonthlyReportState.NOT_GENERATED),
					tuple("2027-02", MonthlyReportState.NOT_GENERATED),
					tuple("2027-01", MonthlyReportState.FAILED),
					tuple("2026-12", MonthlyReportState.GENERATED));
		OffsetDateTime nextTick = OffsetDateTime.parse("2027-03-11T11:00-05:00");
		assertThat(page.items().get(0).nextAttemptAt()).isEqualTo(OffsetDateTime.parse("2027-04-01T06:00-05:00"));
		assertThat(page.items().get(1).nextAttemptAt()).isEqualTo(nextTick);
		assertThat(page.items().get(2).nextAttemptAt()).isEqualTo(nextTick);
		assertThat(page.items().get(2).total()).isNull();
		assertThat(page.items().get(3)).satisfies(december -> {
			assertThat(december.total()).isEqualTo(5);
			assertThat(december.firstReport()).isTrue();
			assertThat(december.nextAttemptAt()).isNull();
			assertThat(december.generatedAt()).isEqualTo(OffsetDateTime.parse("2027-01-01T06:00-05:00"));
		});
	}

	/** Pages of the selector: the second page of size 3 is December only; past the end, empty. */
	@Test
	void pagesTheMonths() {
		assertThat(service.months(PageRequest.of(1, 3)).items()).extracting(MonthlyReportSummaryResponse::period)
			.containsExactly("2026-12");
		assertThat(service.months(PageRequest.of(5, 3)).items()).isEmpty();
	}

	/** December with its net change and the 12 months up to March, oldest first, with gaps in null. */
	@Test
	void readsAMonthWithItsSeries() {
		MonthlyReportDetailResponse detail = service.detail(DECEMBER);

		assertThat(detail.status()).isEqualTo(MonthlyReportState.GENERATED);
		assertThat(detail.netChange()).isEqualTo(-1);
		assertThat(detail.series()).hasSize(12);
		assertThat(detail.series().getFirst().period()).isEqualTo("2026-04");
		assertThat(detail.series().getLast()).isEqualTo(new MonthlySeriesPoint("2027-03", null, null));
		assertThat(detail.series()).filteredOn(point -> point.period().equals("2026-12"))
			.containsExactly(new MonthlySeriesPoint("2026-12", 0, 1));
		assertThat(detail.series()).filteredOn(point -> point.period().equals("2027-01"))
			.containsExactly(new MonthlySeriesPoint("2027-01", null, null));
	}

	/** A failed month answers its status and no figures, so the screen shows no empty chart (CA-02). */
	@Test
	void readsAFailedMonthWithoutFigures() {
		MonthlyReportDetailResponse detail = service.detail(JANUARY);

		assertThat(detail.status()).isEqualTo(MonthlyReportState.FAILED);
		assertThat(detail.total()).isNull();
		assertThat(detail.netChange()).isNull();
	}

	/** A month after the current one or before the first one does not exist; nor the movements of an ungenerated one. */
	@Test
	void refusesTheMonthsOutOfRange() {
		assertThatThrownBy(() -> service.detail(MARCH.plusMonths(1))).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.detail(DECEMBER.minusMonths(1))).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.generatedReport(FEBRUARY)).isInstanceOf(NotFoundException.class);
		assertThat(service.generatedReport(DECEMBER).getId()).isEqualTo(12L);
	}

	private static MonthlyReport generated(YearMonth month, int total, int hires, int departures) {
		MonthlyReport report = new MonthlyReport();
		report.setId(12L);
		report.setPeriod(month.atDay(1));
		report.setStatus(MonthlyReportStatus.GENERATED);
		report.setGeneratedAt(Instant.parse("2027-01-01T11:00:00Z"));
		report.setTotal(total);
		report.setHireCount(hires);
		report.setDepartureCount(departures);
		return report;
	}

}
