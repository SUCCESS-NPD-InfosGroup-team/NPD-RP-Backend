package com.npdinfosgroup.api.notifications.client;

import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default provider ({@code app.mail.provider=log}): writes that an e-mail would have been sent and sends
 * nothing, so tests and environments without a mail account start and run the notices safely.
 * <p>
 * Only counts are logged: the addresses and the content are personal data.
 */
class LogEmailSender implements EmailSender {

	private static final Logger log = LoggerFactory.getLogger(LogEmailSender.class);

	/**
	 * Logs the message instead of sending it.
	 *
	 * @param message the message that would have been sent
	 */
	@Override
	public void send(EmailMessage message) {
		log.info("E-mail not sent (app.mail.provider=log): key {}, {} recipient(s), {} in copy, {} attachment(s)",
				message.idempotencyKey(), message.to().size(), message.cc().size(), message.attachments().size());
	}

}
