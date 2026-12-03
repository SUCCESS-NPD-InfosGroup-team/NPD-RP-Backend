package com.npdinfosgroup.api.notifications.client;

/**
 * An e-mail the provider did not accept (spec CA-03). The message keeps the provider's reason, never a
 * credential.
 */
public class EmailDeliveryException extends RuntimeException {

	private final boolean retryable;

	/**
	 * Creates the exception.
	 *
	 * @param message why the e-mail was not sent
	 * @param retryable whether trying again later can work (the service was down) or not (invalid address,
	 *        rejected credentials)
	 * @param cause the provider's error
	 */
	public EmailDeliveryException(String message, boolean retryable, Throwable cause) {
		super(message, cause);
		this.retryable = retryable;
	}

	/**
	 * Whether trying again later can work.
	 *
	 * @return {@code true} for a temporary failure of the mail service
	 */
	public boolean retryable() {
		return retryable;
	}

}
