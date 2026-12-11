package com.npdinfosgroup.api.reports.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.reports.dto.response.MonthlyReportDetailResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportState;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportSummaryResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlySeriesPoint;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import com.npdinfosgroup.api.shared.dto.PageInfo;
import com.npdinfosgroup.api.shared.dto.PageResponse;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the monthly report for the «Reporte mensual» tab ({@code docs/specs/SCRUM-265/design.md}, API): the
 * months of the selector and one month with the 12-month chart. A month without a row is
 * {@link MonthlyReportState#NOT_GENERATED}. Its movements are read by {@link MonthlyMovementQueryService}.
 */
@Service
public class MonthlyReportQueryService {

	/** Months of the chart (spec CA-01). */
	private static final int SERIES_MONTHS = 12;

	private final MonthlyReportRepository reports;

	private final MonthlyReportSchedule schedule;

	/**
	 * Creates the service.
	 *
	 * @param reports the reports
	 * @param schedule the current month, the first one and when a month is generated
	 */
	MonthlyReportQueryService(MonthlyReportRepository reports, MonthlyReportSchedule schedule) {
		this.reports = reports;
		this.schedule = schedule;
	}

	/**
	 * The months of the selector (spec CA-04), newest first: from the current month, which is not generated
	 * until it closes, back to the first month with a report, or the first period if there is none.
	 *
	 * @param pageable page number and size; its sort is ignored
	 * @return the months with their status and figures
	 */
	@Transactional(readOnly = true)
	public PageResponse<MonthlyReportSummaryResponse> months(Pageable pageable) {
		YearMonth current = schedule.currentMonth();
		long count = ChronoUnit.MONTHS.between(firstMonth(current), current) + 1;
		int size = pageable.getPageSize();
		long skip = (long) pageable.getPageNumber() * size;
		List<MonthlyReportSummaryResponse> items = new ArrayList<>();
		if (skip < count) {
			YearMonth newest = current.minusMonths(skip);
			YearMonth oldest = current.minusMonths(Math.min(count, skip + size) - 1);
			Map<LocalDate, MonthlyReport> found = byPeriod(oldest, newest);
			for (YearMonth month = newest; !month.isBefore(oldest); month = month.minusMonths(1)) {
				items.add(summary(month, found.get(month.atDay(1))));
			}
		}
		return new PageResponse<>(items, new PageInfo(pageable.getPageNumber(), size, count,
				(int) ((count + size - 1) / size)));
	}

	/**
	 * One month (spec CA-01, CA-02): its status and figures, and the hires and departures of the 12 months
	 * that end at the current month, or at this one if it is older.
	 *
	 * @param month the month
	 * @return the report; a month not generated or failed has its status and no figures
	 * @throws NotFoundException if the month is after the current one or before the first one
	 */
	@Transactional(readOnly = true)
	public MonthlyReportDetailResponse detail(YearMonth month) {
		YearMonth current = checkInRange(month);
		MonthlyReportSummaryResponse summary = summary(month, reports.findByPeriod(month.atDay(1)).orElse(null));
		YearMonth end = month.isBefore(current.minusMonths(SERIES_MONTHS - 1L)) ? month : current;
		YearMonth start = end.minusMonths(SERIES_MONTHS - 1L);
		Map<LocalDate, MonthlyReport> found = byPeriod(start, end);
		List<MonthlySeriesPoint> series = new ArrayList<>();
		for (YearMonth point = start; !point.isAfter(end); point = point.plusMonths(1)) {
			MonthlyReport report = generatedOrNull(found.get(point.atDay(1)));
			series.add(new MonthlySeriesPoint(point.toString(), report == null ? null : report.getHireCount(),
					report == null ? null : report.getDepartureCount()));
		}
		Integer netChange = summary.hires() == null ? null : summary.hires() - summary.departures();
		return new MonthlyReportDetailResponse(summary.period(), summary.status(), summary.generatedAt(),
				summary.nextAttemptAt(), summary.firstReport(), summary.total(), summary.hires(), summary.departures(),
				netChange, series);
	}

	/**
	 * The report of a generated month, for its movements.
	 *
	 * @param month the month
	 * @return the report
	 * @throws NotFoundException if the month is out of range or not generated
	 */
	MonthlyReport generatedReport(YearMonth month) {
		checkInRange(month);
		MonthlyReport report = generatedOrNull(reports.findByPeriod(month.atDay(1)).orElse(null));
		if (report == null) {
			throw new NotFoundException(month);
		}
		return report;
	}

	/** The oldest month of the selector, never after the current one. */
	private YearMonth firstMonth(YearMonth current) {
		YearMonth first = reports.findFirstByOrderByPeriodAsc()
			.map(report -> YearMonth.from(report.getPeriod()))
			.filter(earliest -> earliest.isBefore(schedule.firstPeriod()))
			.orElse(schedule.firstPeriod());
		return first.isAfter(current) ? current : first;
	}

	/** The current month, once the month asked for is between the first one and it. */
	private YearMonth checkInRange(YearMonth month) {
		YearMonth current = schedule.currentMonth();
		if (month.isAfter(current) || month.isBefore(firstMonth(current))) {
			throw new NotFoundException(month);
		}
		return current;
	}

	private Map<LocalDate, MonthlyReport> byPeriod(YearMonth from, YearMonth to) {
		return reports.findByPeriodBetweenOrderByPeriodAsc(from.atDay(1), to.atDay(1))
			.stream()
			.collect(Collectors.toMap(MonthlyReport::getPeriod, Function.identity()));
	}

	private static MonthlyReport generatedOrNull(MonthlyReport report) {
		return report != null && report.getStatus() == MonthlyReportStatus.GENERATED ? report : null;
	}

	/** A month with its status (spec CA-02); the figures only when it is generated. */
	private MonthlyReportSummaryResponse summary(YearMonth month, MonthlyReport report) {
		if (generatedOrNull(report) != null) {
			return new MonthlyReportSummaryResponse(month.toString(), MonthlyReportState.GENERATED,
					schedule.toLocal(report.getGeneratedAt()), null, report.isFirstReport(), report.getTotal(),
					report.getHireCount(), report.getDepartureCount());
		}
		boolean failed = report != null;
		return new MonthlyReportSummaryResponse(month.toString(),
				failed ? MonthlyReportState.FAILED : MonthlyReportState.NOT_GENERATED, null,
				schedule.toLocal(nextAttempt(month, failed)), false, null, null, null);
	}

	/** A month not generated yet is generated when due; a failed or missed one at the next tick. */
	private Instant nextAttempt(YearMonth month, boolean failed) {
		Instant dueAt = schedule.dueAt(month);
		if (!failed && schedule.now().isBefore(dueAt)) {
			return dueAt;
		}
		return schedule.nextTick().orElse(null);
	}

}
