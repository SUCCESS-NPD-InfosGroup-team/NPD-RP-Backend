package com.npdinfosgroup.api.notifications.service;

import java.util.Arrays;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;

/**
 * The three configurable notices as the «Avisos» page names them ({@code docs/specs/SCRUM-59/design.md}
 * Decision 4): their path in the API, the roles they go to (SCRUM-313) and their send days (Decision 2).
 */
public enum NoticeKind {

	/** Client contract end (HU-01): to Customer Success, Operations in copy. */
	CLIENT_CONTRACT_END("client-contract-end", NoticeType.CLIENT_CONTRACT_END, Role.CUSTOMER_SUCCESS,
			Role.OPERATIONS_ADMINISTRATOR, 2, 365),

	/** Probation end (HU-02): to Operations. */
	PROBATION_END("probation-end", NoticeType.PROBATION_END, Role.OPERATIONS_ADMINISTRATOR, null, 1, 89),

	/** Assignment end (HU-03): to Customer Success. */
	ASSIGNMENT_END("assignment-end", NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS, null, 3, 365);

	private final String path;

	private final NoticeType type;

	private final Role to;

	private final Role cc;

	private final int sendDayCount;

	private final int maxDays;

	NoticeKind(String path, NoticeType type, Role to, Role cc, int sendDayCount, int maxDays) {
		this.path = path;
		this.type = type;
		this.to = to;
		this.cc = cc;
		this.sendDayCount = sendDayCount;
		this.maxDays = maxDays;
	}

	/**
	 * The notice of a path value.
	 *
	 * @param path {@code client-contract-end}, {@code probation-end} or {@code assignment-end}
	 * @return the notice, or empty for another value
	 */
	public static Optional<NoticeKind> ofPath(String path) {
		return Arrays.stream(values()).filter(kind -> kind.path.equals(path)).findFirst();
	}

	/**
	 * Its name in the API.
	 *
	 * @return the path value
	 */
	public String path() {
		return path;
	}

	/**
	 * Its type in {@code notice} and {@code notice_setting}.
	 *
	 * @return the notice type
	 */
	public NoticeType type() {
		return type;
	}

	/**
	 * The role the notice goes to.
	 *
	 * @return the role of the «Para»
	 */
	public Role to() {
		return to;
	}

	/**
	 * The role in copy, if any.
	 *
	 * @return the role of the «Copia», or empty
	 */
	public Optional<Role> cc() {
		return Optional.ofNullable(cc);
	}

	/**
	 * How many send days the notice has: two for the contract end, one for the probation, three reminders for
	 * the assignment end.
	 *
	 * @return 2, 1 or 3
	 */
	public int sendDayCount() {
		return sendDayCount;
	}

	/**
	 * The most days before the end date a notice can be sent.
	 *
	 * @return 365, or 89 for the probation, which lasts 90 days
	 */
	public int maxDays() {
		return maxDays;
	}

}
