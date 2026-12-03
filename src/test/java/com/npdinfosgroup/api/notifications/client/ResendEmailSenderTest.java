package com.npdinfosgroup.api.notifications.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;

import com.npdinfosgroup.api.notifications.dto.EmailAttachment;
import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * The Resend provider against a mock of its API (SCRUM-28 spec CA-01, CA-03, CA-04, CA-05): the JSON and
 * headers it sends, and which failures can be retried.
 */
class ResendEmailSenderTest {

	private static final String API_KEY = "re_test_123";

	private static final String EMAILS = "https://api.resend.com/emails";

	private final RestClient.Builder builder = RestClient.builder();

	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	private final ResendEmailSender sender = new ResendEmailSender(
			MailClientConfig.resendClient(builder, new ResendProperties(API_KEY, URI.create("https://api.resend.com"),
					Duration.ofSeconds(2), Duration.ofSeconds(10))),
			new NoticeMailProperties(MailProvider.RESEND, "operaciones.npd@infosgroup.com", "NPD Planner"));

	/** The whole message, the API key and the idempotency key reach Resend. */
	@Test
	void sendsTheWholeMessage() {
		server.expect(requestTo(EMAILS))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header(AUTHORIZATION, "Bearer " + API_KEY))
			.andExpect(header(ResendEmailSender.IDEMPOTENCY_HEADER, "notice-7"))
			.andExpect(jsonPath("$.from").value("NPD Planner <operaciones.npd@infosgroup.com>"))
			.andExpect(jsonPath("$.to[0]").value("ventas@infosgroup.com"))
			.andExpect(jsonPath("$.cc[0]").value("operaciones@infosgroup.com"))
			.andExpect(jsonPath("$.subject").value("Contratos por vencer"))
			.andExpect(jsonPath("$.html").value("<p>Hola</p>"))
			.andExpect(jsonPath("$.text").value("Hola"))
			.andExpect(jsonPath("$.attachments[0].filename").value("formato.pdf"))
			.andExpect(jsonPath("$.attachments[0].content").value("AQID"))
			.andRespond(withSuccess("{\"id\":\"49a3999c\"}", MediaType.APPLICATION_JSON));

		sender.send(new EmailMessage(List.of("ventas@infosgroup.com"), List.of("operaciones@infosgroup.com"),
				"Contratos por vencer", "<p>Hola</p>", "Hola",
				List.of(new EmailAttachment("formato.pdf", "application/pdf", new byte[] { 1, 2, 3 })), "notice-7"));

		server.verify();
	}

	/** Without copy, text, attachments or key, those fields and the header are left out. */
	@Test
	void leavesOutTheEmptyParts() {
		server.expect(requestTo(EMAILS))
			.andExpect(headerDoesNotExist(ResendEmailSender.IDEMPOTENCY_HEADER))
			.andExpect(jsonPath("$.cc").doesNotExist())
			.andExpect(jsonPath("$.text").doesNotExist())
			.andExpect(jsonPath("$.attachments").doesNotExist())
			.andRespond(withSuccess());

		sender.send(simpleMessage());

		server.verify();
	}

	/** Resend rejects the message: not retryable, with Resend's reason and never the API key. */
	@Test
	void aRejectedMessageIsNotRetryable() {
		server.expect(requestTo(EMAILS))
			.andRespond(withStatus(HttpStatus.valueOf(422)).contentType(MediaType.APPLICATION_JSON)
				.body("{\"message\":\"The domain is not verified\"}"));
		EmailMessage message = simpleMessage();

		assertThatThrownBy(() -> sender.send(message)).isInstanceOfSatisfying(EmailDeliveryException.class, error -> {
			assertThat(error.retryable()).isFalse();
			assertThat(error.getMessage()).contains("422", "The domain is not verified").doesNotContain(API_KEY);
		});
	}

	/** Too many requests or a server error: retryable. */
	@ParameterizedTest
	@ValueSource(ints = { 429, 500, 503 })
	void aTemporaryFailureIsRetryable(int status) {
		server.expect(requestTo(EMAILS)).andRespond(withStatus(HttpStatus.valueOf(status)));
		EmailMessage message = simpleMessage();

		assertThatThrownBy(() -> sender.send(message)).isInstanceOfSatisfying(EmailDeliveryException.class,
				error -> assertThat(error.retryable()).isTrue());
	}

	/** Resend cannot be reached: retryable. */
	@Test
	void anUnreachableServiceIsRetryable() {
		server.expect(requestTo(EMAILS)).andRespond(withException(new IOException("Connection reset")));
		EmailMessage message = simpleMessage();

		assertThatThrownBy(() -> sender.send(message)).isInstanceOfSatisfying(EmailDeliveryException.class,
				error -> assertThat(error.retryable()).isTrue());
	}

	private static EmailMessage simpleMessage() {
		return new EmailMessage(List.of("ventas@infosgroup.com"), null, "Asunto", "<p>Hola</p>", null, null, null);
	}

}
