package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.npdinfosgroup.api.notifications.client.EmailDeliveryException;
import com.npdinfosgroup.api.notifications.client.EmailSender;
import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Delivery of the notices of the log (SCRUM-27 spec CA-04, design Decision 4), with the sender and the
 * repository mocked: sent, retried, failed for good, and never two outcomes for the same notice.
 */
class NoticeDeliveryServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");

	private final NoticeRepository notices = mock(NoticeRepository.class);

	private final EmailSender sender = mock(EmailSender.class);

	private final NoticeDeliveryService service = new NoticeDeliveryService(notices, sender,
			new NoticeDeliveryProperties(Duration.ofMinutes(30), 3), Clock.fixed(NOW, ZoneId.of("America/Bogota")));

	/** The stored e-mail is sent as it was recorded, with the idempotency key of the notice. */
	@Test
	void sendsTheRecordedEmail() {
		Notice notice = notice(7);
		notice.setCc("operaciones@infosgroup.com");
		notice.setAttachments("evaluacion-prueba.txt");

		assertThat(service.deliver(notice)).isEqualTo(NoticeStatus.SENT);

		ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
		verify(sender).send(sent.capture());
		EmailMessage message = sent.getValue();
		assertThat(message.to()).containsExactly("ventas@infosgroup.com", "lider@infosgroup.com");
		assertThat(message.cc()).containsExactly("operaciones@infosgroup.com");
		assertThat(message.subject()).isEqualTo("Contratos por vencer: Banesco");
		assertThat(message.idempotencyKey()).isEqualTo("notice-7");
		assertThat(message.attachments()).singleElement().satisfies(file -> {
			assertThat(file.fileName()).isEqualTo("evaluacion-prueba.txt");
			assertThat(file.contentType()).isEqualTo("text/plain");
		});
		assertThat(notice.getSentAt()).isEqualTo(NOW);
		assertThat(notice.getAttempts()).isEqualTo(1);
		assertThat(notice.getLastError()).isNull();
		verify(notices).save(notice);
	}

	/** A temporary failure keeps the notice pending, with its reason, to be retried. */
	@Test
	void keepsATemporaryFailurePending() {
		Notice notice = notice(7);
		doThrow(new EmailDeliveryException("Mail service not available", true, null)).when(sender)
			.send(any(EmailMessage.class));

		assertThat(service.deliver(notice)).isEqualTo(NoticeStatus.PENDING);
		assertThat(notice.getAttempts()).isEqualTo(1);
		assertThat(notice.getLastError()).isEqualTo("Mail service not available");
		assertThat(notice.getSentAt()).isNull();
	}

	/** The last allowed attempt that fails marks the notice failed. */
	@Test
	void failsWhenTheAttemptsAreUsedUp() {
		Notice notice = notice(7);
		notice.setAttempts(2);
		doThrow(new EmailDeliveryException("Mail service not available", true, null)).when(sender)
			.send(any(EmailMessage.class));

		assertThat(service.deliver(notice)).isEqualTo(NoticeStatus.FAILED);
		assertThat(notice.getAttempts()).isEqualTo(3);
	}

	/** A permanent failure is not retried, and a long reason fits the column. */
	@Test
	void failsAPermanentFailureAtOnce() {
		Notice notice = notice(7);
		doThrow(new EmailDeliveryException("x".repeat(600), false, null)).when(sender).send(any(EmailMessage.class));

		assertThat(service.deliver(notice)).isEqualTo(NoticeStatus.FAILED);
		assertThat(notice.getLastError()).hasSize(500);
	}

	/** An invalid stored address or a missing attachment fails without calling the provider. */
	@Test
	void failsWhatCanNeverBeSent() {
		Notice badAddress = notice(7);
		badAddress.setRecipients("not-an-address");
		Notice missingFile = notice(8);
		missingFile.setAttachments("no-existe.pdf");

		assertThat(service.deliver(badAddress)).isEqualTo(NoticeStatus.FAILED);
		assertThat(service.deliver(missingFile)).isEqualTo(NoticeStatus.FAILED);
		assertThat(missingFile.getLastError()).contains("no-existe.pdf");
		verify(sender, never()).send(any(EmailMessage.class));
	}

	/**
	 * SCRUM-313 CA-06 and CA-07: a notice recorded with no recipient (no user of the role) or with more than
	 * 50 fails at once with the reason, without calling the provider and without retries.
	 */
	@Test
	void failsWithoutRecipientsOrWithTooMany() {
		Notice noRecipient = notice(9);
		noRecipient.setRecipients("");
		Notice tooMany = notice(10);
		tooMany.setRecipients(IntStream.rangeClosed(1, 51)
			.mapToObj(i -> "cs" + i + "@infosgroup.com")
			.collect(Collectors.joining(",")));

		assertThat(service.deliver(noRecipient)).isEqualTo(NoticeStatus.FAILED);
		assertThat(noRecipient.getLastError()).isEqualTo("An e-mail needs at least one recipient");
		assertThat(service.deliver(tooMany)).isEqualTo(NoticeStatus.FAILED);
		assertThat(tooMany.getLastError()).isEqualTo("An e-mail can have at most 50 recipients, it has 51");
		verify(sender, never()).send(any(EmailMessage.class));
	}

	/** If another run saved the same notice first, this outcome is discarded without an error. */
	@Test
	void discardsTheOutcomeWhenAnotherRunSavedFirst() {
		Notice notice = notice(7);
		when(notices.save(notice)).thenThrow(new ObjectOptimisticLockingFailureException(Notice.class, 7L));

		assertThat(service.deliver(notice)).isEqualTo(NoticeStatus.SENT);
	}

	/** The retry delivers every pending notice and counts the ones sent. */
	@Test
	void retriesEveryPendingNotice() {
		Notice first = notice(7);
		Notice second = notice(8);
		second.setRecipients("not-an-address");
		when(notices.findByStatusOrderByCreatedAtAscIdAsc(NoticeStatus.PENDING)).thenReturn(List.of(first, second));

		assertThat(service.retryPending()).isEqualTo(1);
		assertThat(first.getStatus()).isEqualTo(NoticeStatus.SENT);
		assertThat(second.getStatus()).isEqualTo(NoticeStatus.FAILED);
	}

	private static Notice notice(long id) {
		Notice notice = new Notice();
		notice.setId(id);
		notice.setType(NoticeType.CLIENT_CONTRACT_END);
		notice.setSubjectKey("project:12");
		notice.setDueDate(LocalDate.of(2027, 1, 15));
		notice.setStep(1);
		notice.setRecipients("ventas@infosgroup.com, lider@infosgroup.com");
		notice.setSubject("Contratos por vencer: Banesco");
		notice.setHtml("<p>Banesco</p>");
		notice.setTextBody("Banesco");
		notice.setStatus(NoticeStatus.PENDING);
		notice.setAttempts(0);
		notice.setCreatedAt(NOW);
		return notice;
	}

}
