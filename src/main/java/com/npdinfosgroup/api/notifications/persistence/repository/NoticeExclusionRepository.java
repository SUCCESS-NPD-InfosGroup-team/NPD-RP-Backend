package com.npdinfosgroup.api.notifications.persistence.repository;

import java.util.List;

import com.npdinfosgroup.api.notifications.persistence.entity.NoticeExclusion;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The people left out of each e-mail notice (SCRUM-59).
 */
public interface NoticeExclusionRepository extends JpaRepository<NoticeExclusion, Long> {

	/**
	 * The exclusions of a notice, oldest first.
	 *
	 * @param type the notice type
	 * @return its exclusions
	 */
	@Query("""
			SELECT e FROM NoticeExclusion e, NoticeSetting s
			WHERE s.id = e.noticeSettingId AND s.type = :type
			ORDER BY e.excludedAt, e.id""")
	List<NoticeExclusion> findByType(@Param("type") NoticeType type);

}
