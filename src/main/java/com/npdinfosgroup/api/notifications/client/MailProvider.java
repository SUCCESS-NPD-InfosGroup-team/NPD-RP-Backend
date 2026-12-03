package com.npdinfosgroup.api.notifications.client;

/**
 * Where the e-mails go ({@code app.mail.provider}, {@code docs/specs/SCRUM-28/design.md} Decision 1).
 */
public enum MailProvider {

	/** Written to the log, nothing is sent: tests and environments without a mail account. */
	LOG,

	/** SMTP server of {@code spring.mail.*}: Mailpit in the local stack. */
	SMTP,

	/** Resend HTTP API: production on Railway, which blocks outgoing SMTP. */
	RESEND

}
