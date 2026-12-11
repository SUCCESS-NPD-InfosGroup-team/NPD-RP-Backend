package com.npdinfosgroup.api.reports.job;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.npdinfosgroup.api.reports.service.MonthlyReportRunService;
import org.junit.jupiter.api.Test;

/**
 * The tick only asks the run service for the month that is due (SCRUM-265 design, Decision 3).
 */
class MonthlyReportJobTest {

	/** Each tick runs what is due. */
	@Test
	void runsWhatIsDue() {
		MonthlyReportRunService runService = mock();

		new MonthlyReportJob(runService).tick();

		verify(runService).runDue();
	}

}
