package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.validation.annotation.Validated;

/**
 * Recipients, thresholds and form of the probation end notice to Operations
 * ({@code app.notifications.probation-end.*}, {@code docs/specs/SCRUM-243/design.md} Decision 4).
 * <p>
 * The application does not start if an address is invalid, if there is no Operations address, if a
 * threshold is not positive, or if the form is not a file under {@code mail/attachments/}: a wrong name
 * shows at startup instead of at the first send.
 *
 * @param operations Operations addresses, the only recipients (T-21: NPD leads get no e-mails)
 * @param firstNoticeDays days before day 90 of the first notice (15)
 * @param resendEveryDays days between two notices while no evaluation is logged (7)
 * @param form file name of the evaluation form under {@code mail/attachments/}
 */
@Validated
@ConfigurationProperties("app.notifications.probation-end")
public record ProbationEndProperties(@NotEmpty List<@Email String> operations, @Min(1) int firstNoticeDays,
		@Min(1) int resendEveryDays, @NotBlank String form) {

	/**
	 * Drops the blank addresses, strips the others and checks that the form exists.
	 *
	 * @throws IllegalArgumentException if the form is not a file under {@code mail/attachments/}
	 */
	public ProbationEndProperties {
		operations = operations == null ? List.of()
				: operations.stream().filter(value -> value != null && !value.isBlank()).map(String::strip).toList();
		form = form == null ? null : form.strip();
		if (form != null && !form.isEmpty()
				&& (form.contains("/") || form.contains("\\")
						|| !new ClassPathResource(NoticeDeliveryService.ATTACHMENTS_FOLDER + form).exists())) {
			throw new IllegalArgumentException("app.notifications.probation-end.form is not a file under "
					+ NoticeDeliveryService.ATTACHMENTS_FOLDER + ": " + form);
		}
	}

}
