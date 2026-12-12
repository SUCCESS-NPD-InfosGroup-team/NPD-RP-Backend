package com.npdinfosgroup.api.notifications.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

import com.npdinfosgroup.api.notifications.dto.EmailAttachment;
import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * The SMTP provider (Mailpit in the local stack) builds the whole message and tells retryable failures
 * from permanent ones (SCRUM-28 spec CA-01, CA-03, CA-05), without a real SMTP server.
 */
class SmtpEmailSenderTest {

	private static final NoticeMailProperties PROPERTIES = new NoticeMailProperties(MailProvider.SMTP,
			"operaciones.npd@infosgroup.com", "NPD Planner");

	private final JavaMailSender mailSender = mock(JavaMailSender.class);

	private final SmtpEmailSender sender = new SmtpEmailSender(mailSender, PROPERTIES);

	@BeforeEach
	void createsRealMimeMessages() {
		when(mailSender.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
	}

	/** Sender, recipients, copy, subject, both bodies, the attachment and the key reach the message. */
	@Test
	void sendsTheWholeMessageFromTheOperationsAccount() throws Exception {
		EmailMessage message = new EmailMessage(List.of("ventas@infosgroup.com"), List.of("operaciones@infosgroup.com"),
				"Contratos por vencer: Banesco", "<p>Banesco vence en 30 dias</p>", "Banesco vence en 30 dias",
				List.of(new EmailAttachment("formato.pdf", "application/pdf", new byte[] { 1, 2, 3 })), "notice-7");

		sender.send(message);

		MimeMessage sent = sentMessage();
		assertThat(sent.getFrom()).containsExactly(new InternetAddress("operaciones.npd@infosgroup.com", "NPD Planner"));
		assertThat(sent.getRecipients(RecipientType.TO)).containsExactly(new InternetAddress("ventas@infosgroup.com"));
		assertThat(sent.getRecipients(RecipientType.CC))
			.containsExactly(new InternetAddress("operaciones@infosgroup.com"));
		assertThat(sent.getSubject()).isEqualTo("Contratos por vencer: Banesco");
		assertThat(sent.getHeader(SmtpEmailSender.IDEMPOTENCY_HEADER)).containsExactly("notice-7");
		assertThat(raw(sent)).contains("Banesco vence en 30 dias</p>", "text/plain", "text/html", "formato.pdf");
	}

	/** Without copy, plain text or key, the message is still sent with its HTML body. */
	@Test
	void sendsAnHtmlOnlyMessage() throws Exception {
		sender.send(new EmailMessage(List.of("ventas@infosgroup.com"), null, "Asunto", "<p>Solo HTML</p>", null, null,
				null));

		MimeMessage sent = sentMessage();
		assertThat(sent.getRecipients(RecipientType.CC)).isNull();
		assertThat(sent.getHeader(SmtpEmailSender.IDEMPOTENCY_HEADER)).isNull();
		assertThat(raw(sent)).contains("Solo HTML", "text/html").doesNotContain("text/plain");
	}

	/** The server cannot be reached: the caller can retry later (spec CA-03). */
	@Test
	void anUnavailableServerIsRetryable() {
		doThrow(new MailSendException("Connection refused")).when(mailSender).send(any(MimeMessage.class));
		EmailMessage message = simpleMessage();

		assertThatThrownBy(() -> sender.send(message)).isInstanceOfSatisfying(EmailDeliveryException.class,
				error -> assertThat(error.retryable()).isTrue());
	}

	/** Rejected credentials will not fix themselves: retrying is useless. */
	@Test
	void rejectedCredentialsAreNotRetryable() {
		doThrow(new MailAuthenticationException("535 Authentication failed")).when(mailSender)
			.send(any(MimeMessage.class));
		EmailMessage message = simpleMessage();

		assertThatThrownBy(() -> sender.send(message)).isInstanceOfSatisfying(EmailDeliveryException.class,
				error -> assertThat(error.retryable()).isFalse());
	}

	private static EmailMessage simpleMessage() {
		return new EmailMessage(List.of("ventas@infosgroup.com"), null, "Asunto", "<p>Hola</p>", null, null, null);
	}

	private MimeMessage sentMessage() {
		ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
		verify(mailSender).send(sent.capture());
		return sent.getValue();
	}

	private static String raw(MimeMessage message) throws Exception {
		message.saveChanges();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		message.writeTo(out);
		return out.toString(StandardCharsets.UTF_8);
	}

}
