package com.npdinfosgroup.api.notifications.client;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Creates the one {@link EmailSender} of the configured provider ({@code app.mail.provider},
 * {@code docs/specs/SCRUM-28/design.md} Decision 1).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NoticeMailProperties.class)
class MailClientConfig {

	/**
	 * The sender of the configured provider.
	 *
	 * @param properties the provider and the sender address
	 * @param mailSender Spring's SMTP client, configured by {@code spring.mail.*}
	 * @return the sender every notice uses
	 * @throws IllegalStateException with {@code smtp} and no SMTP client (no {@code spring.mail.host}), so the application
	 *         does not start
	 */
	@Bean
	EmailSender emailSender(NoticeMailProperties properties, ObjectProvider<JavaMailSender> mailSender) {
		return switch (properties.provider()) {
			case LOG -> new LogEmailSender();
			case SMTP -> new SmtpEmailSender(mailSender.getIfAvailable(() -> {
				throw new IllegalStateException("app.mail.provider=smtp needs spring.mail.host (SMTP_HOST)");
			}), properties);
		};
	}

}
