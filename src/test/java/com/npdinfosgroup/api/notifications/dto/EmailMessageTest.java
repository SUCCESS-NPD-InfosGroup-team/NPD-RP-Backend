package com.npdinfosgroup.api.notifications.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A message is checked when it is built, so a notice with no recipient or a malformed address never reaches
 * the mail provider (SCRUM-28 design, overview).
 */
class EmailMessageTest {

	private static final String HTML = "<p>Hola</p>";

	/** Copy and attachments are optional, and the lists cannot be changed afterwards. */
	@Test
	void defaultsTheOptionalListsAndCopiesThem() {
		List<String> to = new ArrayList<>(List.of("ventas@infosgroup.com"));
		EmailMessage message = new EmailMessage(to, null, "Asunto", HTML, null, null, null);
		to.add("otro@infosgroup.com");

		assertThat(message.to()).containsExactly("ventas@infosgroup.com");
		assertThat(message.cc()).isEmpty();
		assertThat(message.attachments()).isEmpty();
	}

	/** A message without recipients cannot be built. */
	@Test
	void needsARecipient() {
		List<String> none = List.of();

		assertThatThrownBy(() -> new EmailMessage(none, null, "Asunto", HTML, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("recipient");
	}

	/** Every address is validated, in "to" and in copy, without repeating it in the error. */
	@ParameterizedTest
	@ValueSource(strings = { "not-an-address", "ana@", "ana torres@infosgroup.com" })
	void rejectsAnInvalidAddress(String address) {
		List<String> invalid = List.of(address);
		List<String> valid = List.of("ok@infosgroup.com");

		assertThatThrownBy(() -> new EmailMessage(invalid, null, "Asunto", HTML, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining(address);
		assertThatThrownBy(() -> new EmailMessage(valid, invalid, "Asunto", HTML, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining(address);
	}

	/** A blank address is rejected too. */
	@Test
	void rejectsABlankAddress() {
		List<String> blank = List.of(" ");

		assertThatThrownBy(() -> new EmailMessage(blank, null, "Asunto", HTML, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	/** SCRUM-313 CA-07: at most 50 recipients, to and cc counted together (Resend's limit). */
	@Test
	void acceptsUpToFiftyRecipients() {
		List<String> to = addresses("to", 40);
		List<String> cc = addresses("cc", 10);

		assertThat(new EmailMessage(to, cc, "Asunto", HTML, null, null, null).cc()).hasSize(10);
		List<String> oneMore = addresses("cc", 11);
		assertThatThrownBy(() -> new EmailMessage(to, oneMore, "Asunto", HTML, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("An e-mail can have at most 50 recipients, it has 51");
	}

	/** The subject and the HTML body are required. */
	@Test
	void needsSubjectAndBody() {
		List<String> to = List.of("ventas@infosgroup.com");

		assertThatThrownBy(() -> new EmailMessage(to, null, " ", HTML, null, null, null))
			.hasMessageContaining("subject");
		assertThatThrownBy(() -> new EmailMessage(to, null, "Asunto", "", null, null, null))
			.hasMessageContaining("HTML");
	}

	/** An attachment keeps its own copy of the bytes and compares by content. */
	@Test
	void attachmentIsImmutableAndComparesByContent() {
		byte[] bytes = { 1, 2, 3 };
		EmailAttachment attachment = new EmailAttachment("formato.pdf", "application/pdf", bytes);
		bytes[0] = 9;
		attachment.content()[1] = 9;

		assertThat(attachment.content()).containsExactly(1, 2, 3);
		assertThat(attachment).isEqualTo(new EmailAttachment("formato.pdf", "application/pdf", new byte[] { 1, 2, 3 }))
			.hasSameHashCodeAs(new EmailAttachment("formato.pdf", "application/pdf", new byte[] { 1, 2, 3 }));
		assertThat(attachment.toString()).contains("bytes=3");
		assertThatThrownBy(() -> new EmailAttachment(" ", "application/pdf", bytes))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private static List<String> addresses(String prefix, int count) {
		return IntStream.rangeClosed(1, count).mapToObj(i -> prefix + i + "@infosgroup.com").toList();
	}

}
