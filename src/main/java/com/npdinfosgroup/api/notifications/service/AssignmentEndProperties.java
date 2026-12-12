package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Recipients and reminder days of the assignment end reminder to Customer Success
 * ({@code app.notifications.assignment-end.*}, {@code docs/specs/SCRUM-244/design.md} Decision 3).
 * <p>
 * The application does not start if an address is invalid, if there is no Operations address, or if the
 * reminder days are missing, negative or not from the first to the last (strictly decreasing).
 *
 * @param customerSuccess Customer Success addresses; may be empty, and then the reminder goes to
 *        Operations only (spec CA-14)
 * @param operations Operations addresses, the recipients when there is no Customer Success address
 * @param reminderDays days before the end date of each reminder, from the first to the last (30, 15, 7)
 */
@Validated
@ConfigurationProperties("app.notifications.assignment-end")
public record AssignmentEndProperties(List<@Email String> customerSuccess, @NotEmpty List<@Email String> operations,
		@NotEmpty List<Integer> reminderDays) {

	/**
	 * Drops the blank addresses and strips the others, and checks the reminder days.
	 *
	 * @throws IllegalArgumentException if a reminder day is missing or negative, or the days are not
	 *         strictly decreasing
	 */
	public AssignmentEndProperties {
		customerSuccess = addresses(customerSuccess);
		operations = addresses(operations);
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

	private static List<String> addresses(List<String> values) {
		return values == null ? List.of()
				: values.stream().filter(value -> value != null && !value.isBlank()).map(String::strip).toList();
	}

}
