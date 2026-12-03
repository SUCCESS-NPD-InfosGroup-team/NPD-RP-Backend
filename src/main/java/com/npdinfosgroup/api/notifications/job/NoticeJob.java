package com.npdinfosgroup.api.notifications.job;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;

import com.npdinfosgroup.api.notifications.service.NoticeDeliveryService;
import com.npdinfosgroup.api.notifications.service.NoticeRunService;
import com.npdinfosgroup.api.notifications.service.NoticeScheduleProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * Runs the e-mail notices on their schedule ({@code docs/specs/SCRUM-27/design.md} Decisions 1 and 4):
 * the daily run at {@code app.notifications.notice-cron} (Bogota time, the time the status bar shows), the
 * retry of pending notices every {@code app.notifications.retry-delay}, and the catch-up at startup.
 */
@Component
class NoticeJob {

	private static final Logger log = LoggerFactory.getLogger(NoticeJob.class);

	private final NoticeRunService runService;

	private final NoticeDeliveryService deliveryService;

	private final NoticeScheduleProperties schedule;

	private final Clock clock;

	/**
	 * Creates the job.
	 *
	 * @param runService runs the notices of a day
	 * @param deliveryService retries the pending notices
	 * @param schedule the daily cron, also read by the status bar
	 * @param clock the application clock, in the business time zone
	 */
	NoticeJob(NoticeRunService runService, NoticeDeliveryService deliveryService, NoticeScheduleProperties schedule,
			Clock clock) {
		this.runService = runService;
		this.deliveryService = deliveryService;
		this.schedule = schedule;
		this.clock = clock;
	}

	/**
	 * The daily run (spec CA-01). With the cron {@code -} (the default) Spring never calls it.
	 */
	@Scheduled(cron = "${app.notifications.notice-cron}", zone = "America/Bogota")
	void runDaily() {
		runService.run(LocalDate.now(clock));
	}

	/**
	 * Retries the notices that could not be sent (spec CA-04). It only finds work after a run.
	 */
	@Scheduled(fixedDelayString = "${app.notifications.retry-delay}",
			initialDelayString = "${app.notifications.retry-delay}")
	void retryPending() {
		int sent = deliveryService.retryPending();
		if (sent > 0) {
			log.info("Retry sent {} pending notice(s)", sent);
		}
	}

	/**
	 * Catch-up of spec CA-03: if the application starts after today's send time and today's run has not
	 * happened (the server was down or restarting at that time), it runs once now. Missed earlier days are
	 * covered by the rules, which always return the latest step reached.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void catchUp() {
		if (!schedule.enabled()) {
			return;
		}
		ZonedDateTime now = ZonedDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		ZonedDateTime firstSendToday = CronExpression.parse(schedule.noticeCron())
			.next(today.atStartOfDay(clock.getZone()).minusSeconds(1));
		boolean sendTimePassed = firstSendToday != null && firstSendToday.toLocalDate().equals(today)
				&& !firstSendToday.isAfter(now);
		if (sendTimePassed && !runService.ranOn(today)) {
			log.info("Today's notices did not run at {}; running them now", firstSendToday.toLocalTime());
			runService.run(today);
		}
	}

}
