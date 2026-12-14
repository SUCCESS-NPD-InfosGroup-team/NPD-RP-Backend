package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Reminder days of the assignment end reminder to Customer Success ({@code app.notifications.assignment-end.*},
 * {@code docs/specs/SCRUM-244/design.md} Decision 3). The recipients are the platform users with the role
 * ({@code docs/specs/SCRUM-313/design.md}), not a setting.
 * <p>
 * The application does not start if the reminder days are missing, negative or not from the first to the
 * last (strictly decreasing).
 *
 * @param reminderDays days before the end date of each reminder, from the first to the last (30, 15, 7)
 */
@Validated
@ConfigurationProperties("app.notifications.assignment-end")
public record AssignmentEndProperties(@NotEmpty List<Integer> reminderDays) {

	/**
	 * Checks the reminder days.
	 *
	 * @throws IllegalArgumentException if a reminder day is missing or negative, or the days are not
	 *         strictly decreasing
	 */
	public AssignmentEndProperties {
		List<Integer> days = reminderDays == null ? List.of() : reminderDays;
		for (int i = 0; i < days.size(); i++) {
			Integer day = days.get(i);
			if (day == null || day < 0 || (i > 0 && day >= days.get(i - 1))) {
				throw new IllegalArgumentException("app.notifications.assignment-end.reminder-days must be days of "
						+ "0 or more, from the first reminder to the last, e.g. 30,15,7: " + days);
			}
		}
		reminderDays = List.copyOf(days);
	}

	/**
	 * Days before the end date of the first reminder, the widest window the rule looks at.
	 *
	 * @return the first reminder day, or 0 without reminder days
	 */
	public int firstReminderDays() {
		return reminderDays.isEmpty() ? 0 : reminderDays.getFirst();
	}

}
