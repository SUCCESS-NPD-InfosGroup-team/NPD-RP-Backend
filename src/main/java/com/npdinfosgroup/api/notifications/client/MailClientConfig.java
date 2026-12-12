package com.npdinfosgroup.api.notifications.client;

import java.net.http.HttpClient;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.client.RestClient;

/**
 * Creates the one {@link EmailSender} of the configured provider ({@code app.mail.provider},
 * {@code docs/specs/SCRUM-28/design.md} Decision 1).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ NoticeMailProperties.class, ResendProperties.class })
class MailClientConfig {

	/**
	 * The sender of the configured provider.
	 *
	 * @param properties the provider and the sender address
	 * @param resend settings of the Resend API
	 * @param mailSender Spring's SMTP client, configured by {@code spring.mail.*}
	 * @return the sender every notice uses
	 * @throws IllegalStateException with {@code smtp} and no SMTP client, or with {@code resend} and no API
	 *         key, so the application does not start
	 */
	@Bean
	EmailSender emailSender(NoticeMailProperties properties, ResendProperties resend,
			ObjectProvider<JavaMailSender> mailSender) {
		return switch (properties.provider()) {
			case LOG -> new LogEmailSender();
			case SMTP -> new SmtpEmailSender(mailSender.getIfAvailable(() -> {
				throw new IllegalStateException("app.mail.provider=smtp needs spring.mail.host (SMTP_HOST)");
			}), properties);
			case RESEND -> new ResendEmailSender(resendClient(RestClient.builder().requestFactory(requestFactory(resend)),
					resend), properties);
		};
	}

	/**
	 * Builds the Resend client on the given builder, so tests can bind a mock server to it.
	 *
	 * @param builder builder with the HTTP settings; it is copied, not changed
	 * @param resend settings of the Resend API
	 * @return the client, with the base URL and the API key
	 * @throws IllegalStateException if the API key is missing
	 */
	static RestClient resendClient(RestClient.Builder builder, ResendProperties resend) {
		if (resend.apiKey() == null || resend.apiKey().isBlank()) {
			throw new IllegalStateException("app.mail.provider=resend needs app.mail.resend.api-key (RESEND_API_KEY)");
		}
		return builder.clone()
			.baseUrl(resend.baseUrl().toString())
			.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + resend.apiKey())
			.build();
	}

	/** Connect and read timeouts of the Resend calls. */
	private static JdkClientHttpRequestFactory requestFactory(ResendProperties resend) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(resend.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(resend.readTimeout());
		return requestFactory;
	}

}
