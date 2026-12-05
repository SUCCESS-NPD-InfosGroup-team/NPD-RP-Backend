package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Recipients and thresholds of the client contract end notice to Sales
 * ({@code app.notifications.client-contract-end.*}, {@code docs/specs/SCRUM-194/design.md} Decision 3).
 * <p>
 * The application does not start if an address is invalid, if there is no Operations address, or if the
 * second notice is not closer to the end than the first one.
 *
 * @param sales Sales addresses; may be empty, and then the notice goes to Operations only (spec CA-06)
 * @param operations Operations addresses, in copy, or the only recipients when there is no Sales address
 * @param firstNoticeDays days before the contract end of the first notice (30)
 * @param secondNoticeDays days before the contract end of the second notice (15)
 */
@Validated
@ConfigurationProperties("app.notifications.client-contract-end")
public record ClientContractEndProperties(List<@Email String> sales, @NotEmpty List<@Email String> operations,
		@Min(1) int firstNoticeDays, @Min(0) int secondNoticeDays) {

	/**
	 * Drops the blank addresses (an empty variable gives one), strips the others and checks the order of
	 * the thresholds.
	 *
	 * @throws IllegalArgumentException if the second notice is not before the first one
	 */
	public ClientContractEndProperties {
		sales = addresses(sales);
		operations = addresses(operations);
		if (secondNoticeDays >= firstNoticeDays) {
			throw new IllegalArgumentException("app.notifications.client-contract-end.second-notice-days ("
					+ secondNoticeDays + ") must be lower than first-notice-days (" + firstNoticeDays + ")");
		}
	}

	private static List<String> addresses(List<String> values) {
		return values == null ? List.of()
				: values.stream().filter(value -> value != null && !value.isBlank()).map(String::strip).toList();
	}

}
