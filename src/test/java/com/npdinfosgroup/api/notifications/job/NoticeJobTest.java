package com.npdinfosgroup.api.notifications.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import com.npdinfosgroup.api.notifications.service.NoticeDeliveryService;
import com.npdinfosgroup.api.notifications.service.NoticeRunService;
import com.npdinfosgroup.api.notifications.service.NoticeScheduleProperties;
import org.junit.jupiter.api.Test;

/**
 * The schedule of the notices (SCRUM-27 spec CA-01, CA-03, CA-04), with a fixed Bogota clock: the daily
 * run asks for today in Bogota, and the catch-up runs only when it should.
 */
class NoticeJobTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

	private static final String EVERY_DAY_AT_7 = "0 0 7 * * *";

	private final NoticeRunService runService = mock(NoticeRunService.class);

	private final NoticeDeliveryService deliveryService = mock(NoticeDeliveryService.class);

	/** At 23:30 in Bogota it is already tomorrow in UTC: the run is still today's. */
	@Test
	void runsTheDayOfBogota() {
		job(EVERY_DAY_AT_7, 23, 30).runDaily();

		verify(runService).run(TODAY);
	}

	/** The retry delegates to the delivery service, also when there is nothing to send. */
	@Test
	void retriesThePendingNotices() {
		when(deliveryService.retryPending()).thenReturn(2, 0);
		NoticeJob job = job(EVERY_DAY_AT_7, 9, 0);

		job.retryPending();
		job.retryPending();

		verify(deliveryService, times(2)).retryPending();
	}

	/** Started at 09:00 after a 07:00 send that did not run: it runs now (spec CA-03). */
	@Test
	void catchesUpAMissedRunOfToday() {
		job(EVERY_DAY_AT_7, 9, 0).catchUp();

		verify(runService).run(TODAY);
	}

	/** Started before today's send time: the schedule will run it, the catch-up does not. */
	@Test
	void doesNotCatchUpBeforeTheSendTime() {
		job(EVERY_DAY_AT_7, 6, 30).catchUp();

		verify(runService, never()).run(any());
	}

	/** Today's run already happened: nothing to catch up. */
	@Test
	void doesNotCatchUpWhenTodayAlreadyRan() {
		when(runService.ranOn(TODAY)).thenReturn(true);

		job(EVERY_DAY_AT_7, 9, 0).catchUp();

		verify(runService, never()).run(any());
	}

	/** With the schedule off ({@code -}, the default) there is no catch-up either. */
	@Test
	void doesNotCatchUpWhileDisabled() {
		job("-", 9, 0).catchUp();

		verify(runService, never()).ranOn(any());
		verify(runService, never()).run(any());
	}

	private NoticeJob job(String cron, int hour, int minute) {
		Clock clock = Clock.fixed(TODAY.atTime(hour, minute).atZone(BOGOTA).toInstant(), BOGOTA);
		return new NoticeJob(runService, deliveryService, new NoticeScheduleProperties(cron), clock);
	}

}
