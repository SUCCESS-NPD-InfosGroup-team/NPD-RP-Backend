package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import com.npdinfosgroup.api.access.dto.response.ActiveUser;
import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;
import org.junit.jupiter.api.Test;

/**
 * The recipients of a notice (SCRUM-59 design, Decision 3): the ACTIVE users of the role but those excluded
 * from that notice, who still get the other notices.
 */
class NoticeRecipientsTest {

	private static final ActiveUser ANA = new ActiveUser(1, "Ana", "ana@infosgroup.com", "customer-success");

	private static final ActiveUser BETO = new ActiveUser(2, "Beto", "beto@infosgroup.com", "customer-success");

	private final UserQueryService users = mock(UserQueryService.class);

	private final NoticeSettingsService settings = mock(NoticeSettingsService.class);

	private final NoticeRecipients recipients = new NoticeRecipients(users, settings);

	/** An excluded user is left out of that notice only (spec CA-03). */
	@Test
	void leavesOutTheUsersExcludedFromTheNotice() {
		when(users.activeUsersWithRole(Role.CUSTOMER_SUCCESS)).thenReturn(List.of(ANA, BETO));
		when(settings.excludedUserIds(NoticeType.ASSIGNMENT_END)).thenReturn(Set.of(2L));
		when(settings.excludedUserIds(NoticeType.CLIENT_CONTRACT_END)).thenReturn(Set.of());

		assertThat(recipients.of(NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS)).containsExactly(ANA.email());
		assertThat(recipients.of(NoticeType.CLIENT_CONTRACT_END, Role.CUSTOMER_SUCCESS)).containsExactly(ANA.email(),
				BETO.email());
	}

	/** Everybody excluded gives an empty list, so the rule falls back as when nobody has the role. */
	@Test
	void givesNothingWhenEverybodyIsExcluded() {
		when(users.activeUsersWithRole(Role.CUSTOMER_SUCCESS)).thenReturn(List.of(ANA));
		when(settings.excludedUserIds(NoticeType.ASSIGNMENT_END)).thenReturn(Set.of(1L));

		assertThat(recipients.of(NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS)).isEmpty();
	}

}
