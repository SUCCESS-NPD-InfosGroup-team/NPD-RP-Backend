package com.npdinfosgroup.api.shared.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security of the API: every call needs a Keycloak access token (JWT), validated against the issuer
 * in {@code KEYCLOAK_ISSUER_URI}.
 * <p>
 * Roles come from the token's {@code realm_access.roles} claim and permissions are checked here, by
 * route and method, so a hidden button in the frontend is never the only barrier. Only the health
 * check and, in dev mode, the API docs are public; every other route needs one of the {@link Role}s,
 * so a valid token without a known role is denied (403).
 * <p>
 * CSRF protection stays on. The resource server skips it for requests with a bearer token, which is
 * how the frontend calls the API, so it only stops writes without token; those answer 401 (see
 * {@link ProblemDetailsSecurityHandler}).
 * <p>
 * Only loaded with the web server: the planner import runs without one and has no requests to secure.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfig {

	private static final String ROLE_PREFIX = "ROLE_";

	/**
	 * Rules of each route, a stateless session and ProblemDetails for 401 and 403.
	 *
	 * @param http security builder
	 * @param errorHandler writes the 401 and 403 responses
	 * @return the filter chain
	 * @throws Exception if the chain cannot be built
	 */
	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, ProblemDetailsSecurityHandler errorHandler) throws Exception {
		String operationsAdministrator = Role.OPERATIONS_ADMINISTRATOR.realmName();
		String customerSuccess = Role.CUSTOMER_SUCCESS.realmName();
		http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
				// The docs are off outside APP_DEV_MODE, so these routes answer 404 there
				.requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/scalar/**", "/error").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/*/planner/resources", "/api/*/planner/resources/npd-leads",
					"/api/*/planner/resources/*/termination",
					"/api/*/planner/resources/*/end-date-extension",
						"/api/*/planner/projects", "/api/*/planner/projects/*/deactivation",
						"/api/*/planner/projects/*/reactivation").hasRole(operationsAdministrator)
				.requestMatchers(HttpMethod.PUT, "/api/*/planner/resources/*", "/api/*/planner/projects/*").hasRole(operationsAdministrator)
				.requestMatchers(HttpMethod.GET, "/api/*/planner/projects/*/candidates").hasRole(operationsAdministrator)
				.requestMatchers(HttpMethod.POST, "/api/*/planner/projects/*/members", "/api/*/planner/projects/*/members/removal")
					.hasRole(operationsAdministrator)
				// Manual run of the e-mail notices; the route only exists in dev mode (SCRUM-27)
				.requestMatchers(HttpMethod.POST, "/api/*/notifications/runs").hasRole(operationsAdministrator)
				// Settings of the e-mail notices, whatever the method: only Operations administrators (SCRUM-59)
				.requestMatchers("/api/*/notifications/settings", "/api/*/notifications/settings/**")
					.hasRole(operationsAdministrator)
				.requestMatchers(HttpMethod.GET, "/api/*/history/resources/*/audit-log").hasRole(operationsAdministrator)
				// Logging history entries: only Operations administrators (SCRUM-196, SCRUM-251, SCRUM-249); Sales / Customer Success only read
				.requestMatchers(HttpMethod.POST, "/api/*/history/resources/*/recognitions",
						"/api/*/history/resources/*/incidents", "/api/*/history/resources/*/evaluations")
					.hasRole(operationsAdministrator)
				// "Último cambio" belongs to the resource detail panel, which every role sees
				.requestMatchers(HttpMethod.GET, "/api/*/history/resources/*/last-change").hasAnyRole(Role.realmNames())
				// The rest of the history: read-only for Sales / Customer Success, no access for the other roles
				.requestMatchers(HttpMethod.GET, "/api/*/history/**").hasAnyRole(operationsAdministrator, customerSuccess)
				// The Tablero and its figures: only Operations administrators (SCRUM-256)
				.requestMatchers(HttpMethod.GET, "/api/*/insights/**").hasRole(operationsAdministrator)
				// The monthly report and its dev-mode generation: only Operations administrators (SCRUM-265)
				.requestMatchers("/api/*/reports/**").hasRole(operationsAdministrator)
				// User management, whatever the method: only Operations administrators
				.requestMatchers("/api/*/access/**").hasRole(operationsAdministrator)
				// Default deny: a valid token without a known role reaches nothing
				.anyRequest().hasAnyRole(Role.realmNames()))
			.oauth2ResourceServer(oauth2 -> oauth2
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
				.authenticationEntryPoint(errorHandler)
				.accessDeniedHandler(errorHandler))
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint(errorHandler)
				.accessDeniedHandler(errorHandler));
		return http.build();
	}

	/**
	 * Reads the user from the token: the name is {@code preferred_username} (what the audit log
	 * records) and the authorities are the realm roles.
	 *
	 * @return the converter
	 */
	static JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setPrincipalClaimName("preferred_username");
		converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::realmRoles);
		return converter;
	}

	/**
	 * Turns the realm roles of the token into {@code ROLE_<name>} authorities.
	 *
	 * @param jwt the token
	 * @return one authority per realm role; none when the claim is missing
	 */
	static Collection<GrantedAuthority> realmRoles(Jwt jwt) {
		Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
		if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
			return List.of();
		}
		return roles.stream()
			.map(role -> (GrantedAuthority) new SimpleGrantedAuthority(ROLE_PREFIX + role))
			.toList();
	}

}
