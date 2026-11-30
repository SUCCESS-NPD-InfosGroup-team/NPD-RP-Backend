package com.npdinfosgroup.api.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

/**
 * What {@link ProblemDetailsSecurityHandler} logs about a denied attempt when the request has no JWT.
 */
class ProblemDetailsSecurityHandlerTest {

	/** Without authentication the user is unknown and there are no roles. */
	@Test
	void logsNothingPersonalWithoutAuthentication() {
		assertThat(ProblemDetailsSecurityHandler.userId(null)).isEqualTo("unknown");
		assertThat(ProblemDetailsSecurityHandler.roles(null)).isEmpty();
	}

	/**
	 * An authentication that is not a JWT has no Keycloak id; only its roles are logged, not its other
	 * authorities.
	 */
	@Test
	void keepsOnlyTheRoles() {
		TestingAuthenticationToken authentication = new TestingAuthenticationToken("ana", null, "ROLE_guest",
				"FACTOR_BEARER");

		assertThat(ProblemDetailsSecurityHandler.userId(authentication)).isEqualTo("unknown");
		assertThat(ProblemDetailsSecurityHandler.roles(authentication)).containsExactly("ROLE_guest");
	}

}
