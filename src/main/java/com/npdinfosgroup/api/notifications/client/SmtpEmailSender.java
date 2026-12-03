package com.npdinfosgroup.api.notifications.client;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

import com.npdinfosgroup.api.notifications.dto.EmailAttachment;
import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * SMTP provider ({@code app.mail.provider=smtp}): sends through the server of {@code spring.mail.*}, which
 * in the local stack is Mailpit, so nothing is delivered for real (spec CA-06).
 * <p>
 * Railway blocks outgoing SMTP, so production uses the Resend provider instead (design Decision 1).
 */
class SmtpEmailSender implements EmailSender {

	/** Header with the idempotency key, so the message can be found in Mailpit by the tests. */
	static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";

	private final JavaMailSender mailSender;

	private final NoticeMailProperties properties;

	/**
	 * Creates the provider.
	 *
	 * @param mailSender Spring's SMTP client, configured by {@code spring.mail.*}
	 * @param properties the sender address and name
	 */
	SmtpEmailSender(JavaMailSender mailSender, NoticeMailProperties properties) {
		this.mailSender = mailSender;
		this.properties = properties;
	}

	/**
	 * Builds the MIME message (HTML and plain text, copy and attachments) and sends it.
	 *
	 * @param message the message to send
	 * @throws EmailDeliveryException retryable when the server could not be reached or refused the send,
	 *         not retryable when the message or the credentials are invalid
	 */
	@Override
	public void send(EmailMessage message) {
		MimeMessage mime;
		try {
			mime = toMime(message);
		}
		catch (MessagingException | UnsupportedEncodingException ex) {
			throw new EmailDeliveryException("The e-mail could not be built: " + ex.getMessage(), false, ex);
		}
		try {
			mailSender.send(mime);
		}
		catch (MailAuthenticationException | MailParseException | MailPreparationException ex) {
			throw new EmailDeliveryException("The SMTP server rejected the e-mail: " + ex.getMessage(), false, ex);
		}
		catch (MailException ex) {
			throw new EmailDeliveryException("The SMTP server is not available: " + ex.getMessage(), true, ex);
		}
	}

	/** The MIME message: always multipart, so it carries both bodies and the attachments. */
	private MimeMessage toMime(EmailMessage message) throws MessagingException, UnsupportedEncodingException {
		MimeMessage mime = mailSender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
		helper.setFrom(properties.from(), properties.fromName());
		helper.setTo(message.to().toArray(String[]::new));
		if (!message.cc().isEmpty()) {
			helper.setCc(message.cc().toArray(String[]::new));
		}
		helper.setSubject(message.subject());
		if (message.text() == null || message.text().isBlank()) {
			helper.setText(message.html(), true);
		}
		else {
			helper.setText(message.text(), message.html());
		}
		for (EmailAttachment attachment : message.attachments()) {
			helper.addAttachment(attachment.fileName(), new ByteArrayResource(attachment.content()),
					attachment.contentType());
		}
		if (message.idempotencyKey() != null) {
			mime.setHeader(IDEMPOTENCY_HEADER, message.idempotencyKey());
		}
		return mime;
	}

}
