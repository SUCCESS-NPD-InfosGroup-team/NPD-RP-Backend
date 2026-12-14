package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.shared.security.Role;
import org.springframework.stereotype.Component;

/**
 * The recipients of the e-mail notices: the platform users with a role ({@code docs/specs/SCRUM-313/design.md}
 * Decisions 1 and 2). The rules call it when they build their notices, so the addresses are stored in the
 * notifications log and a retry goes to the same people.
 */
@Component
class NoticeRecipients {

	private final UserQueryService users;

	/**
	 * Creates the component.
	 *
	 * @param users reads the platform users
	 */
	NoticeRecipients(UserQueryService users) {
		this.users = users;
	}

	/**
	 * The addresses of the ACTIVE users with a role (spec CA-04), read again on every call (spec CA-08).
	 *
	 * @param role the role
	 * @return the addresses, in alphabetical order; empty if no ACTIVE user has the role
	 */
	List<String> of(Role role) {
		return users.activeEmailsWithRole(role);
	}

}
