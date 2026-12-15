package com.npdinfosgroup.api.notifications.service;

import java.util.Arrays;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;

/**
 * The three configurable notices as the «Avisos» page names them ({@code docs/specs/SCRUM-59/design.md}
 * Decision 4): their path in the API and the roles they go to (SCRUM-313).
 */
public enum NoticeKind {

	/** Client contract end (HU-01): to Customer Success, Operations in copy. */
	CLIENT_CONTRACT_END("client-contract-end", NoticeType.CLIENT_CONTRACT_END, Role.CUSTOMER_SUCCESS,
			Role.OPERATIONS_ADMINISTRATOR),

	/** Probation end (HU-02): to Operations. */
	PROBATION_END("probation-end", NoticeType.PROBATION_END, Role.OPERATIONS_ADMINISTRATOR, null),

	/** Assignment end (HU-03): to Customer Success. */
	ASSIGNMENT_END("assignment-end", NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS, null);

	private final String path;

	private final NoticeType type;

	private final Role to;

	private final Role cc;

	NoticeKind(String path, NoticeType type, Role to, Role cc) {
		this.path = path;
		this.type = type;
		this.to = to;
		this.cc = cc;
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

}
