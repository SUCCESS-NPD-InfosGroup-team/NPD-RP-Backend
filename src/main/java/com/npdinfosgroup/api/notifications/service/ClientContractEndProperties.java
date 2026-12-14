package com.npdinfosgroup.api.notifications.service;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Thresholds of the client contract end notice ({@code app.notifications.client-contract-end.*},
 * {@code docs/specs/SCRUM-194/design.md} Decision 3). The recipients are the platform users with the role
 * ({@code docs/specs/SCRUM-313/design.md}), not a setting.
 * <p>
 * The application does not start if the second notice is not closer to the end than the first one.
 *
 * @param firstNoticeDays days before the contract end of the first notice (30)
 * @param secondNoticeDays days before the contract end of the second notice (15)
 */
@Validated
@ConfigurationProperties("app.notifications.client-contract-end")
public record ClientContractEndProperties(@Min(1) int firstNoticeDays, @Min(0) int secondNoticeDays) {

	/**
	 * Checks the order of the thresholds.
	 *
	 * @throws IllegalArgumentException if the second notice is not before the first one
	 */
	public ClientContractEndProperties {
		if (secondNoticeDays >= firstNoticeDays) {
			throw new IllegalArgumentException("app.notifications.client-contract-end.second-notice-days ("
					+ secondNoticeDays + ") must be lower than first-notice-days (" + firstNoticeDays + ")");
		}
	}

}
