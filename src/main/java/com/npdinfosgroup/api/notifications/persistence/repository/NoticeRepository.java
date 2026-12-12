package com.npdinfosgroup.api.notifications.persistence.repository;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The notifications log (SCRUM-27 design, Decision 2).
 */
public interface NoticeRepository extends JpaRepository<Notice, Long> {

	/**
	 * Whether a notice was already recorded, so the run skips it before inserting (the unique key
	 * {@code notice_uk} still stops a race).
	 *
	 * @param type kind of notice
	 * @param subjectKey what it is about, e.g. {@code project:12}
	 * @param dueDate the end date it belongs to
	 * @param step its position for that end date
	 * @return {@code true} if it is already in the log, whatever its state
	 */
	boolean existsByTypeAndSubjectKeyAndDueDateAndStep(NoticeType type, String subjectKey, LocalDate dueDate,
			Integer step);

	/**
	 * Notices in one state, oldest first: the retry delivers the {@code PENDING} ones in this order.
	 *
	 * @param status the state
	 * @return the notices, oldest first
	 */
	List<Notice> findByStatusOrderByCreatedAtAscIdAsc(NoticeStatus status);

}
