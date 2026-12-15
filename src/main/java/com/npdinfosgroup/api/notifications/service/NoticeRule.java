package com.npdinfosgroup.api.notifications.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;

/**
 * One kind of e-mail notice, implemented as a bean by each notice story (SCRUM-194, SCRUM-243,
 * SCRUM-244). The daily run asks every rule what is due and does the rest: recording, rendering, sending
 * and retrying ({@code docs/specs/SCRUM-27/design.md}, rule contract).
 * <p>
 * A rule must respect the contract:
 * <ul>
 * <li>{@link NoticeCandidate#subjectKey()} names what the notice is about and never changes, e.g.
 * {@code project:12} or {@code client:3}.</li>
 * <li>{@link NoticeCandidate#step()} is the position of the notice for its end date (1 = first), not the
 * number of days, so changing a threshold never sends a step again (HU-03 CA-15).</li>
 * <li>For each subject and end date it returns only the latest step already reached whose end date has not
 * passed: a missed run then sends that step once, with the real days remaining (HU-02 CA-11, HU-03
 * CA-16).</li>
 * </ul>
 */
public interface NoticeRule {

	/**
	 * The kind of notice this rule produces.
	 *
	 * @return its type, stored in {@code notice.type}
	 */
	NoticeType type();

	/**
	 * The notices due on a day.
	 *
	 * @param today the day of the run, in the business time zone
	 * @return the notices to send that day; already sent ones are skipped by the run
	 */
	List<NoticeCandidate> dueOn(LocalDate today);

	/**
	 * The notice of the soonest real case in the next {@value #PREVIEW_DAYS} days, as it would be sent on the
	 * day of its first notice, for the preview of the «Avisos» page ({@code docs/specs/SCRUM-59/design.md}
	 * Decision 6). Nothing is recorded or sent.
	 *
	 * @param today the day of the request, in the business time zone
	 * @return the notice, or empty when nothing of this kind ends in the next year
	 */
	Optional<NoticeCandidate> preview(LocalDate today);

	/** How far ahead the preview looks for a real case. */
	int PREVIEW_DAYS = 365;

	/**
	 * The day of the first notice of an end date, or today when that day has passed: the day a preview is
	 * built as.
	 *
	 * @param endDate the end date of the case
	 * @param firstNoticeDays days before the end date of the first notice
	 * @param today the day of the request
	 * @return the later of the two days
	 */
	static LocalDate firstNoticeDay(LocalDate endDate, int firstNoticeDays, LocalDate today) {
		LocalDate first = endDate.minusDays(firstNoticeDays);
		return first.isAfter(today) ? first : today;
	}

}
