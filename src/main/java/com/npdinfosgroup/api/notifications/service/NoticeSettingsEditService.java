package com.npdinfosgroup.api.notifications.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.npdinfosgroup.api.access.dto.response.ActiveUser;
import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.notifications.dto.request.UpdateNoticeSettingCommand;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingResponse;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeExclusion;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeSetting;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeExclusionRepository;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeSettingRepository;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves the send days and the exclusion list of a notice from the «Avisos» page
 * ({@code docs/specs/SCRUM-59/design.md} Decisions 2, 4 and 5). Every error of the form is answered at once,
 * nothing is saved with an error, and a saved change is audited in the same transaction.
 */
@Service
public class NoticeSettingsEditService {

	/** Form of the errors, for {@code validation.notice-setting.*}. */
	static final String SCOPE = "notice-setting";

	private final NoticeSettingsQueryService queries;

	private final NoticeSettingRepository settings;

	private final NoticeExclusionRepository exclusions;

	private final UserQueryService users;

	private final AuditService audit;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param queries reads the notice before and after the change
	 * @param settings the rows of {@code notice_setting}
	 * @param exclusions the rows of {@code notice_exclusion}
	 * @param users the platform users, for the e-mails of the audit log
	 * @param audit the audit log
	 * @param clock gives the moment of an exclusion
	 */
	NoticeSettingsEditService(NoticeSettingsQueryService queries, NoticeSettingRepository settings,
			NoticeExclusionRepository exclusions, UserQueryService users, AuditService audit, Clock clock) {
		this.queries = queries;
		this.settings = settings;
		this.exclusions = exclusions;
		this.users = users;
		this.audit = audit;
		this.clock = clock;
	}

	/**
	 * Replaces the send days and the exclusion list of a notice. The next run uses them (spec CA-01, CA-03,
	 * CA-04), and the audit log keeps who changed what, with the previous and the new value (spec CA-09).
	 *
	 * @param command the notice, its new days and excluded users, and who saves them
	 * @return the notice as saved
	 * @throws com.npdinfosgroup.api.shared.exception.NotFoundException if the notice is not one of the three
	 * @throws ValidationException if a day or an excluded user is not valid (spec CA-07)
	 */
	@Transactional
	public NoticeSettingResponse update(UpdateNoticeSettingCommand command) {
		NoticeKind kind = queries.kindOf(command.type());
		NoticeSetting setting = queries.setting(kind);
		List<NoticeExclusion> current = exclusions.findByType(kind.type());
		Set<Long> before = current.stream().map(NoticeExclusion::getAppUserId).collect(Collectors.toSet());
		List<Integer> sendDays = command.request().sendDays();
		Set<Long> after = new LinkedHashSet<>(
				command.request().excludedUserIds() == null ? List.of() : command.request().excludedUserIds());
		validate(kind, sendDays, after, before);

		Map<String, String> was = snapshot(setting.getSendDays(), before);
		setting.setSendDays(List.copyOf(sendDays));
		exclusions.deleteAll(current.stream().filter(exclusion -> !after.contains(exclusion.getAppUserId())).toList());
		Instant now = clock.instant();
		exclusions.saveAll(after.stream()
			.filter(id -> !before.contains(id))
			.map(id -> exclusion(setting.getId(), id, command.actor(), now))
			.toList());
		audit.recordChanges(NoticeSettingsQueryService.AUDIT_ENTITY, setting.getId(), was,
				snapshot(sendDays, after), command.actor());
		return queries.detail(kind);
	}

	private void validate(NoticeKind kind, List<Integer> sendDays, Set<Long> excluded, Set<Long> alreadyExcluded) {
		List<FieldProblem> problems = new ArrayList<>();
		if (sendDays == null || sendDays.size() != kind.sendDayCount()) {
			problems.add(new FieldProblem("sendDays", FieldErrorCode.INVALID_FORMAT, List.of(kind.sendDayCount()),
					Map.of()));
		}
		else {
			for (int i = 0; i < sendDays.size(); i++) {
				Integer day = sendDays.get(i);
				String field = "sendDays[" + i + "]";
				if (day == null || day < 1 || day > kind.maxDays()) {
					problems.add(new FieldProblem(field, FieldErrorCode.OUT_OF_RANGE, List.of(1, kind.maxDays()),
							Map.of()));
				}
				else if (i > 0 && sendDays.get(i - 1) != null && day >= sendDays.get(i - 1)) {
					problems.add(FieldProblem.of(field, FieldErrorCode.NOT_DESCENDING));
				}
			}
		}
		// A new exclusion must be a recipient of the notice; one already on the list may stay (design Decision 4)
		Set<Long> recipients = Stream.concat(Stream.of(kind.to()), kind.cc().stream())
			.flatMap(role -> users.activeUsersWithRole(role).stream())
			.map(ActiveUser::id)
			.collect(Collectors.toSet());
		excluded.stream()
			.filter(id -> id == null || (!alreadyExcluded.contains(id) && !recipients.contains(id)))
			.map(id -> new FieldProblem("excludedUserIds", FieldErrorCode.UNKNOWN_ID, List.of(),
					id == null ? Map.of() : Map.of("userId", id)))
			.forEach(problems::add);
		if (!problems.isEmpty()) {
			throw new ValidationException(SCOPE, problems);
		}
	}

	/**
	 * A notice as the audit log shows it: its days («30, 15») and the e-mails of its excluded users in
	 * alphabetical order, or no value when nobody is excluded.
	 */
	private Map<String, String> snapshot(List<Integer> days, Set<Long> excludedUserIds) {
		Map<String, String> values = new HashMap<>();
		values.put("sendDays", days.stream().map(String::valueOf).collect(Collectors.joining(", ")));
		values.put("excluded", excludedUserIds.isEmpty() ? null
				: excludedUserIds.stream().map(id -> users.get(id).email()).sorted().collect(Collectors.joining(", ")));
		return values;
	}

	private static NoticeExclusion exclusion(long settingId, long userId, String actor, Instant at) {
		NoticeExclusion exclusion = new NoticeExclusion();
		exclusion.setNoticeSettingId(settingId);
		exclusion.setAppUserId(userId);
		exclusion.setExcludedBy(actor);
		exclusion.setExcludedAt(at);
		return exclusion;
	}

}
