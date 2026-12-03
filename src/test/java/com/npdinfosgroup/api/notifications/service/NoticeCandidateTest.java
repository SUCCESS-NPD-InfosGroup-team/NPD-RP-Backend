package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import org.junit.jupiter.api.Test;

/** A rule's candidate is checked before the run records it (SCRUM-27 design, rule contract). */
class NoticeCandidateTest {

	private static final LocalDate DUE = LocalDate.of(2027, 1, 15);

	private static final NoticeContent CONTENT = new NoticeContent("Contratos por vencer", null, null, null, null,
			null);

	private static final List<String> TO = List.of("ventas@infosgroup.com");

	/** Missing copy and attachments become empty lists, and the lists are copies. */
	@Test
	void defaultsAndCopiesTheLists() {
		List<String> to = new ArrayList<>(TO);
		NoticeCandidate candidate = new NoticeCandidate("project:12", DUE, 1, to, null, "Asunto", CONTENT, null);
		to.add("otro@infosgroup.com");

		assertThat(candidate.to()).containsExactly("ventas@infosgroup.com");
		assertThat(candidate.cc()).isEmpty();
		assertThat(candidate.attachments()).isEmpty();
	}

	/** Copy and attachments given are kept. */
	@Test
	void keepsCopyAndAttachments() {
		NoticeCandidate candidate = new NoticeCandidate("employee:45", DUE, 2, TO, List.of("operaciones@infosgroup.com"),
				"Asunto", CONTENT, List.of("evaluacion.pdf"));

		assertThat(candidate.cc()).containsExactly("operaciones@infosgroup.com");
		assertThat(candidate.attachments()).containsExactly("evaluacion.pdf");
	}

	/** Subject key, end date, a positive step, a recipient, a subject line and the content are required. */
	@Test
	void rejectsAnIncompleteCandidate() {
		List<String> none = List.of();

		assertThatThrownBy(() -> new NoticeCandidate(null, DUE, 1, TO, null, "Asunto", CONTENT, null))
			.hasMessageContaining("subject key");
		assertThatThrownBy(() -> new NoticeCandidate(" ", DUE, 1, TO, null, "Asunto", CONTENT, null))
			.hasMessageContaining("subject key");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", null, 1, TO, null, "Asunto", CONTENT, null))
			.hasMessageContaining("end date");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 0, TO, null, "Asunto", CONTENT, null))
			.hasMessageContaining("step");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 1, none, null, "Asunto", CONTENT, null))
			.hasMessageContaining("recipient");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 1, null, null, "Asunto", CONTENT, null))
			.hasMessageContaining("recipient");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 1, TO, null, null, CONTENT, null))
			.hasMessageContaining("subject line");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 1, TO, null, "", CONTENT, null))
			.hasMessageContaining("subject line");
		assertThatThrownBy(() -> new NoticeCandidate("project:12", DUE, 1, TO, null, "Asunto", null, null))
			.hasMessageContaining("content");
	}

}
