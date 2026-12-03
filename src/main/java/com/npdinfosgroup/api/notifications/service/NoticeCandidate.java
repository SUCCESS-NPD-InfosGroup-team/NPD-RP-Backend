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
 * @param to recipients
 * @param cc recipients in copy, may be empty
 * @param subject subject line of the e-mail
 * @param content title, intro, table and action, rendered in the shared layout (SCRUM-28)
 * @param attachments file names under {@code mail/attachments/}, may be empty
 */
public record NoticeCandidate(String subjectKey, LocalDate dueDate, int step, List<String> to, List<String> cc,
		String subject, NoticeContent content, List<String> attachments) {

}
