package com.npdinfosgroup.api.notifications.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The notifications log against a real PostgreSQL (SCRUM-27 design, Decision 2): the unique key that stops
 * a duplicate notice and the pending query.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticePersistenceTest {

	private static final LocalDate DUE = LocalDate.of(2027, 1, 15);

	private static final Instant CREATED = Instant.parse("2026-12-16T12:00:00Z");

	@Autowired
	private NoticeRepository notices;

	/** Leaves the log empty for the next test. */
	@AfterEach
	void cleanUp() {
		notices.deleteAll();
	}

	/** Every column is saved and read back, starting at version 0. */
	@Test
	void savesTheWholeNotice() {
		Notice saved = notices.saveAndFlush(notice("project:12", DUE, 1, CREATED));

		Notice read = notices.findById(saved.getId()).orElseThrow();
		assertThat(read.getType()).isEqualTo(NoticeType.CLIENT_CONTRACT_END);
		assertThat(read.getDueDate()).isEqualTo(DUE);
		assertThat(read.getRecipients()).isEqualTo("ventas@infosgroup.com");
		assertThat(read.getHtml()).isEqualTo("<p>Banesco</p>");
		assertThat(read.getStatus()).isEqualTo(NoticeStatus.PENDING);
		assertThat(read.getVersion()).isZero();
	}

	/** The same notice (type, subject, end date, step) cannot be recorded twice (spec CA-02). */
	@Test
	void rejectsTheSameNoticeTwice() {
		notices.saveAndFlush(notice("project:12", DUE, 1, CREATED));
		Notice duplicate = notice("project:12", DUE, 1, CREATED.plusSeconds(60));

		assertThatThrownBy(() -> notices.saveAndFlush(duplicate)).isInstanceOf(DataIntegrityViolationException.class);
	}

	/** A new end date or a new step is a new notice (spec CA-05), and the lookup tells them apart. */
	@Test
	void acceptsAnotherEndDateOrStep() {
		notices.saveAndFlush(notice("project:12", DUE, 1, CREATED));
		notices.saveAndFlush(notice("project:12", DUE.plusMonths(3), 1, CREATED));
		notices.saveAndFlush(notice("project:12", DUE, 2, CREATED));

		assertThat(notices.count()).isEqualTo(3);
		assertThat(notices.existsByTypeAndSubjectKeyAndDueDateAndStep(NoticeType.CLIENT_CONTRACT_END, "project:12",
				DUE, 2))
			.isTrue();
		assertThat(notices.existsByTypeAndSubjectKeyAndDueDateAndStep(NoticeType.PROBATION_END, "project:12", DUE, 2))
			.isFalse();
	}

	/** Only pending notices come back, oldest first. */
	@Test
	void listsPendingOldestFirst() {
		Notice newer = notices.save(notice("project:1", DUE, 1, CREATED.plusSeconds(60)));
		Notice older = notices.save(notice("project:2", DUE, 1, CREATED));
		Notice sent = notice("project:3", DUE, 1, CREATED.minusSeconds(60));
		sent.setStatus(NoticeStatus.SENT);
		sent.setSentAt(CREATED);
		notices.saveAndFlush(sent);

		assertThat(notices.findByStatusOrderByCreatedAtAscIdAsc(NoticeStatus.PENDING)).extracting(Notice::getId)
			.containsExactly(older.getId(), newer.getId());
	}

	/** A sent notice always has its send time, and only a sent one has it. */
	@Test
	void sentAtMatchesTheStatus() {
		Notice sentWithoutTime = notice("project:12", DUE, 1, CREATED);
		sentWithoutTime.setStatus(NoticeStatus.SENT);

		assertThatThrownBy(() -> notices.saveAndFlush(sentWithoutTime))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private static Notice notice(String subjectKey, LocalDate dueDate, int step, Instant createdAt) {
		Notice notice = new Notice();
		notice.setType(NoticeType.CLIENT_CONTRACT_END);
		notice.setSubjectKey(subjectKey);
		notice.setDueDate(dueDate);
		notice.setStep(step);
		notice.setRecipients("ventas@infosgroup.com");
		notice.setSubject("Contratos por vencer: Banesco");
		notice.setHtml("<p>Banesco</p>");
		notice.setTextBody("Banesco");
		notice.setStatus(NoticeStatus.PENDING);
		notice.setAttempts(0);
		notice.setCreatedAt(createdAt);
		return notice;
	}

}
