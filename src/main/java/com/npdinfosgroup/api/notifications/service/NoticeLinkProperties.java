package com.npdinfosgroup.api.notifications.service;

import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Base URL of the frontend, for the buttons of the e-mail notices ({@code app.notifications.frontend-url},
 * {@code docs/specs/SCRUM-194/design.md} Decision 3). Shared by every notice story.
 *
 * @param frontendUrl base URL of the frontend, without the trailing slash; empty means no button
 */
@ConfigurationProperties("app.notifications")
public record NoticeLinkProperties(String frontendUrl) {

	/**
	 * Strips the value and its trailing slashes, and rejects anything that is not a web link, since it goes
	 * into an {@code href}.
	 *
	 * @throws IllegalArgumentException if the value is not empty and not an http(s) URL
	 */
	public NoticeLinkProperties {
		frontendUrl = frontendUrl == null ? "" : frontendUrl.strip().replaceAll("/+$", "");
		if (!frontendUrl.isEmpty() && !frontendUrl.startsWith("https://") && !frontendUrl.startsWith("http://")) {
			throw new IllegalArgumentException("app.notifications.frontend-url must be an http(s) URL");
		}
	}

	/**
	 * The page of a project in the frontend.
	 *
	 * @param projectId project id
	 * @return its URL, or empty when no frontend URL is configured
	 */
	public Optional<String> projectUrl(long projectId) {
		return frontendUrl.isEmpty() ? Optional.empty() : Optional.of(frontendUrl + "/proyectos/" + projectId);
	}

	/**
	 * The history of a collaborator in the frontend, where Operations logs the evaluation (SCRUM-243).
	 *
	 * @param employeeId employee id
	 * @return its URL, or empty when no frontend URL is configured
	 */
	public Optional<String> historyUrl(long employeeId) {
		return frontendUrl.isEmpty() ? Optional.empty()
				: Optional.of(frontendUrl + "/recursos/" + employeeId + "/historial");
	}

	/**
	 * The «Arribos próximos» page of the frontend, with the assignments about to end (SCRUM-244).
	 *
	 * @return its URL, or empty when no frontend URL is configured
	 */
	public Optional<String> arrivalsUrl() {
		return frontendUrl.isEmpty() ? Optional.empty() : Optional.of(frontendUrl + "/arribos-proximos");
	}

}
