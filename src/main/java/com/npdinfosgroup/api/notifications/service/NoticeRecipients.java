package com.npdinfosgroup.api.notifications.service;

import java.util.List;
import java.util.Set;

import com.npdinfosgroup.api.access.dto.response.ActiveUser;
import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;
import org.springframework.stereotype.Component;

/**
 * The recipients of the e-mail notices: the platform users with a role ({@code docs/specs/SCRUM-313/design.md}
 * Decisions 1 and 2). The rules call it when they build their notices, so the addresses are stored in the
 * notifications log and a retry goes to the same people. The people excluded from a notice are left out
 * ({@code docs/specs/SCRUM-59/design.md} Decision 3).
 */
@Component
class NoticeRecipients {

	private final UserQueryService users;

	private final NoticeSettingsService settings;

	/**
	 * Creates the component.
	 *
	 * @param users reads the platform users
	 * @param settings gives the people excluded from each notice
	 */
	NoticeRecipients(UserQueryService users, NoticeSettingsService settings) {
		this.users = users;
		this.settings = settings;
	}

	/**
	 * The addresses of the ACTIVE users with a role (SCRUM-313 CA-04), but those excluded from the notice
	 * (SCRUM-59 CA-03), read again on every call (SCRUM-313 CA-08, SCRUM-59 CA-04). The rules fall back to
	 * Operations when nobody is left, as when nobody has the role.
	 *
	 * @param type the notice
	 * @param role the role
	 * @return the addresses, in alphabetical order; empty if no ACTIVE user of the role is left
	 */
	List<String> of(NoticeType type, Role role) {
		Set<Long> excluded = settings.excludedUserIds(type);
		return users.activeUsersWithRole(role)
			.stream()
			.filter(user -> !excluded.contains(user.id()))
			.map(ActiveUser::email)
			.toList();
	}

}
