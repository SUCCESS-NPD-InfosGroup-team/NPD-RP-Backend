package com.npdinfosgroup.api.notifications.client;

import java.net.URI;
import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the Resend provider ({@code app.mail.resend.*}, {@code docs/specs/SCRUM-28/design.md}
 * Decisions 1 and 3), the one Keycloak already uses in production. Only the API key has no default; it is
 * required only with {@code app.mail.provider=resend}.
 *
 * @param apiKey API key of the Resend account ({@code RESEND_API_KEY}); never logged
 * @param baseUrl base URL of the API
 * @param connectTimeout time to open the connection
 * @param readTimeout time to wait for the answer
 */
@Validated
@ConfigurationProperties("app.mail.resend")
public record ResendProperties(String apiKey, @NotNull @DefaultValue("https://api.resend.com") URI baseUrl,
		@NotNull @DefaultValue("2s") Duration connectTimeout, @NotNull @DefaultValue("10s") Duration readTimeout) {

}
