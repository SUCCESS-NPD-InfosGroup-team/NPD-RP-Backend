package com.npdinfosgroup.api.notifications.client;

import com.npdinfosgroup.api.notifications.dto.EmailMessage;

/**
 * Sends the e-mail notices through the provider configured in {@code app.mail.provider}
 * ({@code docs/specs/SCRUM-28/design.md}). Callers never know which provider is behind it.
 * <p>
 * It tries once: retrying is up to the caller (the notice job, SCRUM-27), which keeps the state of each
 * notice.
 */
public interface EmailSender {

	/**
	 * Sends one message from the shared Operations account ({@code app.mail.from}).
	 *
	 * @param message the recipients, subject, bodies and attachments
	 * @throws EmailDeliveryException if the provider did not accept it; {@link EmailDeliveryException#retryable()}
	 *         tells whether trying again later can work
	 */
	void send(EmailMessage message);

}
