package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;
import org.junit.jupiter.api.Test;

/**
 * The three configurable notices (SCRUM-59 design, Decision 4): their path and roles.
 */
class NoticeKindTest {

	/** Each notice is found by its path; another value finds nothing. */
	@Test
	void findsANoticeByItsPath() {
		assertThat(NoticeKind.ofPath("client-contract-end")).contains(NoticeKind.CLIENT_CONTRACT_END);
		assertThat(NoticeKind.ofPath("probation-end")).contains(NoticeKind.PROBATION_END);
		assertThat(NoticeKind.ofPath("assignment-end")).contains(NoticeKind.ASSIGNMENT_END);
		assertThat(NoticeKind.ofPath("vacation-summary")).isEmpty();
	}

	/** The roles of SCRUM-313 of each notice. */
	@Test
	void knowsTheRolesOfEachNotice() {
		assertThat(NoticeKind.CLIENT_CONTRACT_END.type()).isEqualTo(NoticeType.CLIENT_CONTRACT_END);
		assertThat(NoticeKind.CLIENT_CONTRACT_END.to()).isEqualTo(Role.CUSTOMER_SUCCESS);
		assertThat(NoticeKind.CLIENT_CONTRACT_END.cc()).contains(Role.OPERATIONS_ADMINISTRATOR);
		assertThat(NoticeKind.PROBATION_END.to()).isEqualTo(Role.OPERATIONS_ADMINISTRATOR);
		assertThat(NoticeKind.PROBATION_END.cc()).isEmpty();
	}

}
