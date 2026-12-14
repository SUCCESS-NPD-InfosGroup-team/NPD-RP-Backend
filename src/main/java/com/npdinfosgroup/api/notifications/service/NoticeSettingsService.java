package com.npdinfosgroup.api.notifications.service;

import java.util.List;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeSetting;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The settings of the e-mail notices that the Operations administrator changes from the «Avisos» page
 * ({@code docs/specs/SCRUM-59/design.md} Decision 1). They are read on every call, so the next run uses a
 * change without a deployment.
 */
@Service
public class NoticeSettingsService {

	private final NoticeSettingRepository settings;

	/**
	 * Creates the service.
	 *
	 * @param settings the rows of {@code notice_setting}
	 */
	NoticeSettingsService(NoticeSettingRepository settings) {
		this.settings = settings;
	}

	/**
	 * The days before the end date of each notice of a type, from the first notice to the last: the client
	 * contract end has two, the probation end one and the assignment end three (design Decision 2).
	 *
	 * @param type the notice type
	 * @return the days, strictly decreasing
	 * @throws IllegalStateException if the type has no row, which the migration seeds for every type
	 */
	@Transactional(readOnly = true)
	public List<Integer> sendDays(NoticeType type) {
		return List.copyOf(setting(type).getSendDays());
	}

	private NoticeSetting setting(NoticeType type) {
		return settings.findByType(type)
			.orElseThrow(() -> new IllegalStateException("No notice_setting row for " + type));
	}

}
