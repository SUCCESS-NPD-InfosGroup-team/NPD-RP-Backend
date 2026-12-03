package com.npdinfosgroup.api.notifications.client;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
	 * @return the sender every notice uses
	 */
	@Bean
	EmailSender emailSender(NoticeMailProperties properties) {
		return switch (properties.provider()) {
			case LOG -> new LogEmailSender();
		};
	}

}
