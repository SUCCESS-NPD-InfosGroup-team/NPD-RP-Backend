package com.npdinfosgroup.api.reports.persistence.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;

/**
 * The monthly reports, one per month (SCRUM-265).
 */
public interface MonthlyReportRepository extends JpaRepository<MonthlyReport, Long> {

	/**
	 * The report of a month, whatever its status.
	 *
	 * @param period first day of the month
	 * @return the report, or empty if the month was never attempted
	 */
	Optional<MonthlyReport> findByPeriod(LocalDate period);

	/**
	 * The reports of a range of months, for the selector and the 12-month series.
	 *
	 * @param from first day of the first month, included
	 * @param to first day of the last month, included
	 * @return the reports, oldest first
	 */
	List<MonthlyReport> findByPeriodBetweenOrderByPeriodAsc(LocalDate from, LocalDate to);

	/**
	 * The oldest report, where the months of the selector start.
	 *
	 * @return the report, or empty if there is none yet
	 */
	Optional<MonthlyReport> findFirstByOrderByPeriodAsc();

	/**
	 * The latest report of a status before a month: the list a new report compares with to find its hires.
	 *
	 * @param period first day of the month being generated, excluded
	 * @param status {@code GENERATED}
	 * @return the report, or empty for the first report
	 */
	Optional<MonthlyReport> findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(LocalDate period,
			MonthlyReportStatus status);

}
