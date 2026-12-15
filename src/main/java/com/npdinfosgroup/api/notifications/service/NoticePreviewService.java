package com.npdinfosgroup.api.notifications.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.npdinfosgroup.api.access.service.UserQueryService;
import com.npdinfosgroup.api.notifications.dto.response.NoticePreviewRecipientResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticePreviewResponse;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.shared.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The preview of a notice for the «Avisos» page ({@code docs/specs/SCRUM-59/design.md} Decision 6): the
 * e-mail its rule would send for the soonest real case, rendered with the shared layout, and the users of its
 * roles with the excluded ones marked (spec CA-06).
 */
@Service
public class NoticePreviewService {

	private final NoticeSettingsQueryService queries;

	private final Map<NoticeType, NoticeRule> rules;

	private final NoticeSettingsService settings;

	private final UserQueryService users;

	private final NoticeEmailRenderer renderer;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param queries finds the notice of a path
	 * @param rules the rule of each notice
	 * @param settings the exclusion lists
	 * @param users the platform users of each role
	 * @param renderer the shared layout of the e-mails
	 * @param clock the application clock, for today in Bogota
	 */
	NoticePreviewService(NoticeSettingsQueryService queries, List<NoticeRule> rules, NoticeSettingsService settings,
			UserQueryService users, NoticeEmailRenderer renderer, Clock clock) {
		this.queries = queries;
		this.rules = rules.stream().collect(Collectors.toMap(NoticeRule::type, Function.identity()));
		this.settings = settings;
		this.users = users;
		this.renderer = renderer;
		this.clock = clock;
	}

	/**
	 * The preview of a notice. Nothing is recorded or sent.
	 *
	 * @param path the notice in the API, for example {@code client-contract-end}
	 * @return the e-mail and its recipients, or {@code available = false} when nothing ends in the next year
	 * @throws com.npdinfosgroup.api.shared.exception.NotFoundException if the path is not one of the three
	 */
	@Transactional(readOnly = true)
	public NoticePreviewResponse preview(String path) {
		NoticeKind kind = queries.kindOf(path);
		Set<Long> excluded = settings.excludedUserIds(kind.type());
		List<NoticePreviewRecipientResponse> to = recipients(kind.to(), excluded);
		List<NoticePreviewRecipientResponse> cc = kind.cc().map(role -> recipients(role, excluded)).orElse(List.of());
		return rules.get(kind.type())
			.preview(LocalDate.now(clock))
			.map(notice -> new NoticePreviewResponse(true, notice.subject(), to, cc,
					renderer.render(notice.content()).html()))
			.orElse(new NoticePreviewResponse(false, null, to, cc, null));
	}

	private List<NoticePreviewRecipientResponse> recipients(Role role, Set<Long> excluded) {
		return users.activeUsersWithRole(role)
			.stream()
			.map(user -> new NoticePreviewRecipientResponse(user.fullName(), user.email(), excluded.contains(user.id())))
			.toList();
	}

}
