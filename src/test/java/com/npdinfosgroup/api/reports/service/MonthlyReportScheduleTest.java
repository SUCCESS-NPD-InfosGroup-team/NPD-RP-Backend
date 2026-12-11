package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

/**
 * The calendar of the monthly report and its settings (SCRUM-265 design, Decision 3 and Settings).
 */
class MonthlyReportScheduleTest {

	private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

	/** The calendar: due on the 1st at 06:00, closed at midnight, next tick on the hour, none when off. */
	@Test
	void computesTheCalendar() {
		MonthlyReportSchedule schedule = schedule("2026-12-11T15:20:00Z", "0 0 * * * *");

		assertThat(schedule.dueAt(DECEMBER)).isEqualTo(Instant.parse("2027-01-01T11:00:00Z"));
		assertThat(schedule.closeOf(DECEMBER)).isEqualTo(Instant.parse("2027-01-01T05:00:00Z"));
		assertThat(schedule.nextTick()).contains(Instant.parse("2026-12-11T16:00:00Z"));
		assertThat(schedule.currentMonth()).isEqualTo(DECEMBER);
		assertThat(schedule("2026-12-11T15:20:00Z", "-").nextTick()).isEmpty();
	}

	/** A cron typo stops the startup; {@code -} turns the tick off. */
	@Test
	void validatesTheCron() {
		assertThatThrownBy(() -> new MonthlyReportProperties("every hour", LocalTime.of(6, 0), DECEMBER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(new MonthlyReportProperties("-", LocalTime.of(6, 0), DECEMBER).enabled()).isFalse();
	}

	/** A moment as the API returns it, with the Bogota offset; none stays none. */
	@Test
	void writesMomentsInBogota() {
		MonthlyReportSchedule schedule = schedule("2026-12-11T15:20:00Z", "-");

		assertThat(schedule.toLocal(Instant.parse("2027-01-01T11:00:00Z")))
			.isEqualTo(OffsetDateTime.parse("2027-01-01T06:00-05:00"));
		assertThat(schedule.toLocal(null)).isNull();
		assertThat(schedule.firstPeriod()).isEqualTo(DECEMBER);
	}

	private static MonthlyReportSchedule schedule(String now, String cron) {
		return new MonthlyReportSchedule(new MonthlyReportProperties(cron, LocalTime.of(6, 0), DECEMBER),
				Clock.fixed(Instant.parse(now), ZoneId.of("America/Bogota")));
	}

}
