package com.npdinfosgroup.api.access.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.npdinfosgroup.api.access.persistence.entity.AppUser;
import com.npdinfosgroup.api.access.persistence.entity.AppUserState;
import com.npdinfosgroup.api.access.persistence.repository.AppUserRepository;
import com.npdinfosgroup.api.planner.service.NpdLeadEmployeeService;
import com.npdinfosgroup.api.shared.security.Role;
import org.junit.jupiter.api.Test;

/**
 * The addresses of the notice recipients ({@code docs/specs/SCRUM-313/design.md} Decision 1): only the
 * ACTIVE users of the role are asked for, by its realm name. The integration tests of the notices check the
 * query against the database.
 */
class UserQueryServiceTest {

	private final AppUserRepository users = mock(AppUserRepository.class);

	private final UserQueryService service = new UserQueryService(users, mock(NpdLeadEmployeeService.class));

	/** The addresses of the ACTIVE users of the role, in the order of the repository. */
	@Test
	void givesTheAddressesOfTheActiveUsersOfARole() {
		when(users.findByRoleAndStateOrderByEmailAsc("customer-success", AppUserState.ACTIVE))
			.thenReturn(List.of(user("ana@infosgroup.com"), user("beto@infosgroup.com")));

		assertThat(service.activeEmailsWithRole(Role.CUSTOMER_SUCCESS)).containsExactly("ana@infosgroup.com",
				"beto@infosgroup.com");
	}

	/** No ACTIVE user of the role gives an empty list, never null. */
	@Test
	void givesNothingWithoutActiveUsers() {
		when(users.findByRoleAndStateOrderByEmailAsc("operations-administrator", AppUserState.ACTIVE))
			.thenReturn(List.of());

		assertThat(service.activeEmailsWithRole(Role.OPERATIONS_ADMINISTRATOR)).isEmpty();
	}

	private static AppUser user(String email) {
		AppUser user = new AppUser();
		user.setEmail(email);
		return user;
	}

}
