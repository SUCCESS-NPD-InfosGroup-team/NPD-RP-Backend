package com.npdinfosgroup.api.notifications.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.npdinfosgroup.api.access.dto.response.ActiveUser;
import com.npdinfosgroup.api.access.dto.response.UserResponse;
import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.notifications.client.NoticeMailProperties;
import com.npdinfosgroup.api.notifications.dto.response.NoticeExclusionResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeLastChangeResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeRoleResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingSummaryResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingsResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeUserResponse;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeExclusion;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeSetting;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeExclusionRepository;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeSettingRepository;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * * Reads the settings of the notices for the «Avisos» page ({@code docs/specs/SCRUM-59/design.md} Decision 4):
 * their send days, their fixed sender and recipients, and their exclusion lists.
 */
@Service
public class NoticeSettingsQueryService {

	/** Audited table of the settings, as {@code audit_log.entity_type}. */
	static final String AUDIT_ENTITY = "notice_setting";

	private final NoticeSettingRepository settings;

	private final NoticeExclusionRepository exclusions;

	private final UserQueryService users;

	private final AuditService audit;

	private final NoticeMailProperties mail;

	private final ProbationEndProperties probation;

	/**
	 * Creates the service.
	 *
	 * @param settings the rows of {@code notice_setting}
	 * @param exclusions the rows of {@code notice_exclusion}
	 * @param users the platform users, for the recipients and the names
	 * @param audit the audit log, for the last change
	 * @param mail the sender
	 * @param probation the resend interval of the probation end notice
	 */
	NoticeSettingsQueryService(NoticeSettingRepository settings, NoticeExclusionRepository exclusions,
			UserQueryService users, AuditService audit, NoticeMailProperties mail, ProbationEndProperties probation) {
		this.settings = settings;
		this.exclusions = exclusions;
		this.users = users;
		this.audit = audit;
		this.mail = mail;
		this.probation = probation;
	}

	/**
	 * The three notices with their send days and how many people each one excludes, for the list of the page.
	 *
	 * @return the notices, in the order of the page
	 */
	@Transactional(readOnly = true)
	public NoticeSettingsResponse list() {
		return new NoticeSettingsResponse(Arrays.stream(NoticeKind.values())
			.map(kind -> new NoticeSettingSummaryResponse(kind.path(), setting(kind).getSendDays(),
					exclusions.findByType(kind.type()).size()))
			.toList());
	}

	/**
	 * One notice with everything its page shows.
	 *
	 * @param path the notice in the API, for example {@code client-contract-end}
	 * @return the notice
	 * @throws NotFoundException if the path is not one of the three notices
	 */
	@Transactional(readOnly = true)
	public NoticeSettingResponse detail(String path) {
		return detail(kindOf(path));
	}

	/**
	 * One notice with everything its page shows, also after a change is saved.
	 *
	 * @param kind the notice
	 * @return the notice
	 */
	@Transactional(readOnly = true)
	public NoticeSettingResponse detail(NoticeKind kind) {
		NoticeSetting setting = setting(kind);
		List<ActiveUser> to = users.activeUsersWithRole(kind.to());
		List<ActiveUser> cc = kind.cc().map(users::activeUsersWithRole).orElse(List.of());
		List<NoticeUserResponse> recipients = new ArrayList<>();
		to.forEach(user -> recipients.add(recipient(user)));
		cc.forEach(user -> recipients.add(recipient(user)));
		return new NoticeSettingResponse(kind.path(), setting.getSendDays(),
				kind == NoticeKind.PROBATION_END ? probation.resendEveryDays() : null, mail.from(),
				new NoticeRoleResponse(kind.to().realmName(), to.size()),
				kind.cc().map(role -> new NoticeRoleResponse(role.realmName(), cc.size())).orElse(null), recipients,
				exclusions.findByType(kind.type()).stream().map(this::exclusion).toList(),
				audit.findLastChange(AUDIT_ENTITY, setting.getId())
					.map(change -> new NoticeLastChangeResponse(users.displayNameOf(change.actor()),
							change.occurredAt()))
					.orElse(null));
	}

	/**
	 * The notice of a path value.
	 *
	 * @param path the notice in the API
	 * @return the notice
	 * @throws NotFoundException if the path is not one of the three notices
	 */
	NoticeKind kindOf(String path) {
		return NoticeKind.ofPath(path).orElseThrow(() -> new NotFoundException(path));
	}

	/**
	 * The row of a notice.
	 *
	 * @param kind the notice
	 * @return its settings, seeded by the migration
	 */
	NoticeSetting setting(NoticeKind kind) {
		return settings.findByType(kind.type())
			.orElseThrow(() -> new IllegalStateException("No notice_setting row for " + kind.type()));
	}

	private NoticeExclusionResponse exclusion(NoticeExclusion exclusion) {
		UserResponse user = users.get(exclusion.getAppUserId());
		return new NoticeExclusionResponse(user.id(), user.fullName(), user.email(), user.role(),
				users.displayNameOf(exclusion.getExcludedBy()), exclusion.getExcludedAt());
	}

	private static NoticeUserResponse recipient(ActiveUser user) {
		return new NoticeUserResponse(user.id(), user.fullName(), user.email(), user.role());
	}

}
