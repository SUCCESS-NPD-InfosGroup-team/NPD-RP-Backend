package com.npdinfosgroup.api.notifications.persistence.repository;

import java.util.Optional;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeSetting;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The settings of the e-mail notices, one row per notice type (SCRUM-59).
 */
public interface NoticeSettingRepository extends JpaRepository<NoticeSetting, Long> {

	/**
	 * The settings of a notice.
	 *
	 * @param type the notice type
	 * @return its row, seeded by the migration for every type
	 */
	Optional<NoticeSetting> findByType(NoticeType type);

}
