package com.npdinfosgroup.api.reports.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;

/**
 * The monthly report table (SCRUM-265): the entity matches the migration, one report per month, and a
 * generated report needs its figures.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MonthlyReportRepositoryTest {

	private static final LocalDate AUGUST = LocalDate.of(2031, 8, 1);

	private static final LocalDate SEPTEMBER = LocalDate.of(2031, 9, 1);

	@Autowired
	private MonthlyReportRepository reports;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the reports of the test, with their rows. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM monthly_report WHERE period >= DATE '2031-01-01'").update();
	}

	/** The latest generated report before a month is the one the hires compare with; a failed one is not. */
	@Test
	void findsTheReportsByMonth() {
		MonthlyReport august = reports.save(generated(AUGUST));
		reports.save(failed(SEPTEMBER));

		assertThat(reports.findByPeriod(SEPTEMBER)).get().extracting(MonthlyReport::getStatus)
			.isEqualTo(MonthlyReportStatus.FAILED);
		assertThat(reports.findByPeriodBetweenOrderByPeriodAsc(AUGUST, SEPTEMBER)).extracting(MonthlyReport::getPeriod)
			.containsExactly(AUGUST, SEPTEMBER);
		assertThat(reports.findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(SEPTEMBER.plusMonths(1),
				MonthlyReportStatus.GENERATED))
			.get()
			.extracting(MonthlyReport::getId)
			.isEqualTo(august.getId());
		assertThat(reports.findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(AUGUST, MonthlyReportStatus.GENERATED)
			.filter(report -> report.getPeriod().getYear() == 2031)).isEmpty();
	}

	/** A month has one report: a second one is refused by the unique key (HU-01 CA-02). */
	@Test
	void keepsOneReportPerMonth() {
		reports.saveAndFlush(generated(AUGUST));

		assertThatThrownBy(() -> reports.saveAndFlush(generated(AUGUST)))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	/** A generated report needs its figures, so a half-written report is never read as generated. */
	@Test
	void refusesAGeneratedReportWithoutFigures() {
		MonthlyReport report = generated(AUGUST);
		report.setTotal(null);

		assertThatThrownBy(() -> reports.saveAndFlush(report)).isInstanceOf(DataIntegrityViolationException.class);
	}

	private static MonthlyReport generated(LocalDate period) {
		MonthlyReport report = new MonthlyReport();
		report.setPeriod(period);
		report.setStatus(MonthlyReportStatus.GENERATED);
		report.setGeneratedAt(Instant.parse("2031-09-01T11:00:00Z"));
		report.setTotal(40);
		report.setHireCount(2);
		report.setDepartureCount(1);
		report.setAttempts(1);
		report.setLastAttemptAt(Instant.parse("2031-09-01T11:00:00Z"));
		return report;
	}

	private static MonthlyReport failed(LocalDate period) {
		MonthlyReport report = new MonthlyReport();
		report.setPeriod(period);
		report.setStatus(MonthlyReportStatus.FAILED);
		report.setAttempts(1);
		report.setLastAttemptAt(Instant.parse("2031-10-01T11:00:00Z"));
		report.setFailureReason("boom");
		return report;
	}

}
