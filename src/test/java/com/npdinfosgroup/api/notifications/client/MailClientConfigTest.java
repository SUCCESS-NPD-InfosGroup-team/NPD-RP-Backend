package com.npdinfosgroup.api.notifications.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * The provider of {@code app.mail.provider} decides the one {@link EmailSender}, and invalid settings stop
 * the startup (SCRUM-28 design, Decisions 1 and 3).
 */
class MailClientConfigTest {

	private final ApplicationContextRunner context = new ApplicationContextRunner()
		.withUserConfiguration(MailClientConfig.class)
		.withPropertyValues("app.mail.from=operaciones.npd@infosgroup.com", "app.mail.from-name=NPD Planner");

	/** {@code log}, the default of every environment, sends nothing and never fails. */
	@Test
	void logProviderOnlyLogs() {
		context.withPropertyValues("app.mail.provider=log").run(started -> {
			assertThat(started).hasNotFailed().getBean(EmailSender.class).isInstanceOf(LogEmailSender.class);
			started.getBean(EmailSender.class)
				.send(new EmailMessage(List.of("ventas@infosgroup.com"), null, "Asunto", "<p>Hola</p>", null, null,
						"notice-1"));
		});
	}

	/** {@code smtp} uses Spring's SMTP client (Mailpit in the local stack). */
	@Test
	void smtpProviderUsesTheSmtpClient() {
		context.withPropertyValues("app.mail.provider=smtp")
			.withBean(JavaMailSender.class, JavaMailSenderImpl::new)
			.run(started -> assertThat(started).hasNotFailed()
				.getBean(EmailSender.class)
				.isInstanceOf(SmtpEmailSender.class));
	}

	/** {@code smtp} without an SMTP client does not start. */
	@Test
	void smtpProviderNeedsAnSmtpClient() {
		context.withPropertyValues("app.mail.provider=smtp")
			.run(started -> assertThat(started).hasFailed()
				.getFailure()
				.rootCause()
				.hasMessageContaining("spring.mail.host"));
	}

	/** {@code resend} with its API key uses the Resend API. */
	@Test
	void resendProviderUsesTheResendApi() {
		context.withPropertyValues("app.mail.provider=resend", "app.mail.resend.api-key=re_test_123")
			.run(started -> assertThat(started).hasNotFailed()
				.getBean(EmailSender.class)
				.isInstanceOf(ResendEmailSender.class));
	}

	/** {@code resend} without an API key does not start. */
	@Test
	void resendProviderNeedsAnApiKey() {
		context.withPropertyValues("app.mail.provider=resend")
			.run(started -> assertThat(started).hasFailed()
				.getFailure()
				.rootCause()
				.hasMessageContaining("RESEND_API_KEY"));
	}

	/** A sender that is not an e-mail address, or no provider, stops the startup. */
	@Test
	void invalidSettingsDoNotStart() {
		context.withPropertyValues("app.mail.provider=log", "app.mail.from=operaciones")
			.run(started -> assertThat(started).hasFailed());
		new ApplicationContextRunner().withUserConfiguration(MailClientConfig.class)
			.withPropertyValues("app.mail.from=operaciones.npd@infosgroup.com", "app.mail.from-name=NPD Planner")
			.run(started -> assertThat(started).hasFailed());
	}

}
