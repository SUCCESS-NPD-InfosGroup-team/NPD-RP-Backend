package com.npdinfosgroup.api.reports.job;

import com.npdinfosgroup.api.reports.service.MonthlyReportRunService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The hourly tick of the monthly report ({@code docs/specs/SCRUM-265/design.md}, Decision 3): one entry point
 * that generates the month that closed once it is due, retries it every hour while it fails and catches up
 * after a restart. With the cron {@code -} Spring never calls it.
 */
@Component
class MonthlyReportJob {

	private final MonthlyReportRunService runService;

	/**
	 * Creates the job.
	 *
	 * @param runService decides what is due and generates it
	 */
	MonthlyReportJob(MonthlyReportRunService runService) {
		this.runService = runService;
	}

	/**
	 * Generates the month that closed, if it is due and not generated yet.
	 */
	@Scheduled(cron = "${app.reports.monthly.cron}", zone = "America/Bogota")
	void tick() {
		runService.runDue();
	}

}
