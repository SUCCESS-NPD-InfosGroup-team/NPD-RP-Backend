package com.npdinfosgroup.api.reports.service;

import java.time.LocalTime;
import java.time.YearMonth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.validation.annotation.Validated;

/**
 * When the monthly report is generated ({@code app.reports.monthly.*}, {@code docs/specs/SCRUM-265/design.md}
 * Decision 3 and Settings). The application does not start if a value is missing or the cron is invalid.
 *
 * @param cron Spring cron of the tick that generates, retries and catches up, in America/Bogota; {@code -}
 *        ({@link Scheduled#CRON_DISABLED}) turns it off
 * @param generateAt time of the 1st from which the month that just closed is due
 * @param firstPeriod first month ever generated: earlier months are never rebuilt (spec Q-02)
 */
@Validated
@ConfigurationProperties("app.reports.monthly")
public record MonthlyReportProperties(@NotBlank String cron, @NotNull LocalTime generateAt,
		@NotNull YearMonth firstPeriod) {

	/**
	 * Rejects a cron that is neither valid nor {@code -}, so a typo stops the startup.
	 *
	 * @param cron the configured expression
	 * @param generateAt the configured time
	 * @param firstPeriod the configured month
	 * @throws IllegalArgumentException if the cron is not a valid expression
	 */
	public MonthlyReportProperties {
		if (cron != null && !cron.isBlank() && !Scheduled.CRON_DISABLED.equals(cron)
				&& !CronExpression.isValidExpression(cron)) {
			throw new IllegalArgumentException("app.reports.monthly.cron is not a valid cron expression: " + cron);
		}
	}

	/**
	 * Whether the tick runs.
	 *
	 * @return {@code false} when the cron is {@code -}
	 */
	public boolean enabled() {
		return !Scheduled.CRON_DISABLED.equals(cron);
	}

}
