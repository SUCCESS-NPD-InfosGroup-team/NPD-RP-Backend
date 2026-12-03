package com.npdinfosgroup.api.notifications.client;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the e-mail notices ({@code app.mail.*}, {@code docs/specs/SCRUM-28/design.md} Decision 3).
 * <p>
 * The application does not start if one is missing or invalid.
 *
 * @param provider where the e-mails go
 * @param from address every notice is sent from: the shared Operations NPD account (HE-04 CA-10)
 * @param fromName name shown as the sender
 */
@Validated
@ConfigurationProperties("app.mail")
public record NoticeMailProperties(@NotNull MailProvider provider, @NotBlank @Email String from,
		@NotBlank String fromName) {

}
