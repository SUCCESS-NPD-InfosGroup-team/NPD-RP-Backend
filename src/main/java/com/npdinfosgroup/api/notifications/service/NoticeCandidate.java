package com.npdinfosgroup.api.notifications.service;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;

/**
 * A notice a {@link NoticeRule} says is due today, before it is recorded and sent.
 *
 * @param subjectKey what the notice is about, e.g. {@code project:12}
 * @param dueDate the end date the notice belongs to
 * @param step position of the notice for that end date (1 = first)
 * @param to recipients; may be empty when no user has the role, and then the notice is recorded and its
 *        delivery fails with the reason (SCRUM-313 CA-06)
 * @param cc recipients in copy, may be empty
 * @param subject subject line of the e-mail
 * @param content title, intro, table and action, rendered in the shared layout (SCRUM-28)
 * @param attachments file names under {@code mail/attachments/}, may be empty
 */
public record NoticeCandidate(String subjectKey, LocalDate dueDate, int step, List<String> to, List<String> cc,
		String subject, NoticeContent content, List<String> attachments) {

	/**
	 * Checks what the run needs and keeps its own copy of the lists, so a rule can pass {@code null} for
	 * an empty list.
	 *
	 * @throws IllegalArgumentException if the subject key, end date, subject line or content is missing, or
	 *         the step is not positive
	 */
	public NoticeCandidate {
		if (subjectKey == null || subjectKey.isBlank() || dueDate == null || subject == null || subject.isBlank()
				|| content == null) {
			throw new IllegalArgumentException("A notice needs its subject key, end date, subject line and content");
		}
		if (step < 1) {
			throw new IllegalArgumentException("The step of a notice starts at 1");
		}
		to = to == null ? List.of() : List.copyOf(to);
		cc = cc == null ? List.of() : List.copyOf(cc);
		attachments = attachments == null ? List.of() : List.copyOf(attachments);
	}

}
