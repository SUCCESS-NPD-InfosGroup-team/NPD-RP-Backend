package com.npdinfosgroup.api.reports.service;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.Optional;

import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * The calendar of the monthly report ({@code docs/specs/SCRUM-265/design.md}, Decision 3), shared by the tick
 * that generates it and the screen that says when it will be generated: when a month closes, when it is due
 * and when the next tick runs. Times are in the business time zone of the clock.
 */
@Component
public class MonthlyReportSchedule {

	private final MonthlyReportProperties properties;

	private final Clock clock;

	/**
	 * Creates the calendar.
	 *
	 * @param properties the tick, the time it is due and the first month
	 * @param clock the application clock, in America/Bogota
	 */
	MonthlyReportSchedule(MonthlyReportProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * The current month, still open.
	 *
	 * @return today's month in the business time zone
	 */
	public YearMonth currentMonth() {
		return YearMonth.now(clock);
	}

	/**
	 * The first month ever generated (spec Q-02).
	 *
	 * @return the month of {@code app.reports.monthly.first-period}
	 */
	public YearMonth firstPeriod() {
		return properties.firstPeriod();
	}

	/**
	 * The moment a month closes: the start of the next one.
	 *
	 * @param month the month
	 * @return its end, excluded
	 */
	public Instant closeOf(YearMonth month) {
		return month.plusMonths(1).atDay(1).atStartOfDay(clock.getZone()).toInstant();
	}

	/**
	 * The moment a month is due: the 1st of the next month at {@code generate-at} («Se genera solo el 01 nov
	 * 2026 a las 06:00»).
	 *
	 * @param month the month
	 * @return when the tick generates it
	 */
	public Instant dueAt(YearMonth month) {
		return month.plusMonths(1).atDay(1).atTime(properties.generateAt()).atZone(clock.getZone()).toInstant();
	}

	/**
	 * When the tick runs next, the retry of a failed month.
	 *
	 * @return the next tick after now, or empty while the tick is off
	 */
	public Optional<Instant> nextTick() {
		if (!properties.enabled()) {
			return Optional.empty();
		}
		ZonedDateTime next = CronExpression.parse(properties.cron()).next(ZonedDateTime.now(clock));
		return Optional.ofNullable(next).map(ZonedDateTime::toInstant);
	}

	/**
	 * A moment as the API returns it, with the business offset.
	 *
	 * @param instant the moment, or {@code null}
	 * @return the same moment in America/Bogota, or {@code null}
	 */
	public OffsetDateTime toLocal(Instant instant) {
		return instant == null ? null : OffsetDateTime.ofInstant(instant, clock.getZone());
	}

	/**
	 * The moment of now, for the code that compares with the dates above.
	 *
	 * @return now
	 */
	public Instant now() {
		return Instant.now(clock);
	}

}
