package com.npdinfosgroup.api.notifications.client;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Resend provider ({@code app.mail.provider=resend}): sends through the Resend HTTP API, because Railway
 * blocks outgoing SMTP ({@code docs/specs/SCRUM-28/design.md} Decision 1).
 * <p>
 * The idempotency key of the message goes in Resend's {@code Idempotency-Key} header, so a retry after a
 * lost answer never delivers the notice twice (spec CA-04).
 */
class ResendEmailSender implements EmailSender {

	/** Header Resend uses to drop a second request with the same key (24 h). */
	static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

	private final RestClient client;

	private final NoticeMailProperties properties;

	/**
	 * Creates the provider.
	 *
	 * @param client client of the Resend API, with its base URL and API key
	 * @param properties the sender address and name
	 */
	ResendEmailSender(RestClient client, NoticeMailProperties properties) {
		this.client = client;
		this.properties = properties;
	}

	/**
	 * Sends the message with {@code POST /emails}.
	 *
	 * @param message the message to send
	 * @throws EmailDeliveryException retryable for a timeout, a connection error, 429 or 5xx; not retryable
	 *         when Resend rejects the message or the key (4xx). The reason is Resend's, never the API key
	 */
	@Override
	public void send(EmailMessage message) {
		try {
			client.post()
				.uri("/emails")
				.contentType(MediaType.APPLICATION_JSON)
				.headers(headers -> {
					if (message.idempotencyKey() != null) {
						headers.set(IDEMPOTENCY_HEADER, message.idempotencyKey());
					}
				})
				.body(body(message))
				.retrieve()
				.toBodilessEntity();
		}
		catch (RestClientResponseException ex) {
			boolean retryable = ex.getStatusCode().is5xxServerError()
					|| ex.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value();
			throw new EmailDeliveryException(
					"Resend answered " + ex.getStatusCode().value() + ": " + ex.getResponseBodyAsString(), retryable, ex);
		}
		catch (ResourceAccessException ex) {
			throw new EmailDeliveryException("Resend is not reachable: " + ex.getMessage(), true, ex);
		}
	}

	/** The JSON of Resend's send endpoint; empty optional fields are left out. */
	private Map<String, Object> body(EmailMessage message) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("from", properties.fromName() + " <" + properties.from() + ">");
		body.put("to", message.to());
		if (!message.cc().isEmpty()) {
			body.put("cc", message.cc());
		}
		body.put("subject", message.subject());
		body.put("html", message.html());
		if (message.text() != null && !message.text().isBlank()) {
			body.put("text", message.text());
		}
		if (!message.attachments().isEmpty()) {
			List<Map<String, String>> files = message.attachments()
				.stream()
				.map(file -> Map.of("filename", file.fileName(), "content",
						Base64.getEncoder().encodeToString(file.content())))
				.toList();
			body.put("attachments", files);
		}
		return body;
	}

}
