package com.npdinfosgroup.api.notifications.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.validation.annotation.Validated;

/**
 * Thresholds and form of the probation end notice to Operations ({@code app.notifications.probation-end.*},
 * {@code docs/specs/SCRUM-243/design.md} Decision 4). The recipients are the platform users with the role
 * ({@code docs/specs/SCRUM-313/design.md}), not a setting.
 * <p>
 * The application does not start if a threshold is not positive, or if the form is not a file under
 * {@code mail/attachments/}: a wrong name shows at startup instead of at the first send.
 *
 * @param firstNoticeDays days before day 90 of the first notice (15)
 * @param resendEveryDays days between two notices while no evaluation is logged (7)
 * @param form file name of the evaluation form under {@code mail/attachments/}
 */
@Validated
@ConfigurationProperties("app.notifications.probation-end")
public record ProbationEndProperties(@Min(1) int firstNoticeDays, @Min(1) int resendEveryDays,
		@NotBlank String form) {

	/**
	 * Strips the form name and checks that the form exists.
	 *
	 * @throws IllegalArgumentException if the form is not a file under {@code mail/attachments/}
	 */
	public ProbationEndProperties {
		form = form == null ? null : form.strip();
		if (form != null && !form.isEmpty()
				&& (form.contains("/") || form.contains("\\")
						|| !new ClassPathResource(NoticeDeliveryService.ATTACHMENTS_FOLDER + form).exists())) {
			throw new IllegalArgumentException("app.notifications.probation-end.form is not a file under "
					+ NoticeDeliveryService.ATTACHMENTS_FOLDER + ": " + form);
		}
	}

}
