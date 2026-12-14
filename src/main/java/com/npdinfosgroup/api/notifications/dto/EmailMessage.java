package com.npdinfosgroup.api.notifications.dto;

import java.util.List;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

public record EmailMessage(List<String> to, List<String> cc, String subject, String html, String text,
		List<EmailAttachment> attachments, String idempotencyKey) {

	// Resend's limit, to and cc together; checked for every provider (SCRUM-313 CA-07)
	public static final int MAX_RECIPIENTS = 50;

	public EmailMessage {
		if (to == null || to.isEmpty()) {
			throw new IllegalArgumentException("An e-mail needs at least one recipient");
		}
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("An e-mail needs a subject");
		}
		if (html == null || html.isBlank()) {
			throw new IllegalArgumentException("An e-mail needs an HTML body");
		}
		to = List.copyOf(to);
		cc = cc == null ? List.of() : List.copyOf(cc);
		attachments = attachments == null ? List.of() : List.copyOf(attachments);
		if (to.size() + cc.size() > MAX_RECIPIENTS) {
			throw new IllegalArgumentException("An e-mail can have at most " + MAX_RECIPIENTS + " recipients, it has "
					+ (to.size() + cc.size()));
		}
		to.forEach(EmailMessage::checkAddress);
		cc.forEach(EmailMessage::checkAddress);
	}

	private static void checkAddress(String address) {
		if (address == null || address.isBlank()) {
			throw new IllegalArgumentException("Empty e-mail address");
		}
		try {
			new InternetAddress(address, true).validate();
		}
		catch (AddressException ex) {
			// The address is not repeated in the message: it is personal data and may reach the log
			throw new IllegalArgumentException("Invalid e-mail address", ex);
		}
	}

}
