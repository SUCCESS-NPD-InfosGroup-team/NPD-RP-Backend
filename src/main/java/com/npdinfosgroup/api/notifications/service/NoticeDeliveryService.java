package com.npdinfosgroup.api.notifications.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.npdinfosgroup.api.notifications.client.EmailDeliveryException;
import com.npdinfosgroup.api.notifications.client.EmailSender;
import com.npdinfosgroup.api.notifications.dto.EmailAttachment;
import com.npdinfosgroup.api.notifications.dto.EmailMessage;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Sends the notices of the notifications log and saves how each delivery went
 * ({@code docs/specs/SCRUM-27/design.md} Decision 4): sent, pending to retry, or failed for good.
 * <p>
 * The e-mail is sent outside any transaction, so the database connection is not held while the mail
 * provider answers; only the save of the outcome is transactional (the repository's own).
 */
@Service
public class NoticeDeliveryService {

	private static final Logger log = LoggerFactory.getLogger(NoticeDeliveryService.class);

	/** Folder of the files a notice can attach, e.g. the probation evaluation form (HU-02 CA-07). */
	static final String ATTACHMENTS_FOLDER = "mail/attachments/";

	/** Length of {@code notice.last_error}. */
	private static final int MAX_ERROR_LENGTH = 500;

	private final NoticeRepository notices;

	private final EmailSender sender;

	private final NoticeDeliveryProperties properties;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param notices the notifications log
	 * @param sender the e-mail sender of the configured provider (SCRUM-28)
	 * @param properties the attempts before giving up
	 * @param clock the application clock, for the send time
	 */
	NoticeDeliveryService(NoticeRepository notices, EmailSender sender, NoticeDeliveryProperties properties,
			Clock clock) {
		this.notices = notices;
		this.sender = sender;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * Sends one notice and saves the outcome (spec CA-04): {@code SENT} when the provider accepts it;
	 * still {@code PENDING} after a temporary failure, to be retried; {@code FAILED} when it can never be
	 * sent (invalid address, missing attachment, rejected credentials) or its attempts are used up.
	 * <p>
	 * The idempotency key {@code notice-<id>} lets the provider drop a second copy of the same notice
	 * (SCRUM-28 design, Decision 1). If another delivery of the same notice saved first, this outcome is
	 * discarded (optimistic locking) and the notice keeps the other one.
	 *
	 * @param notice a pending notice of the log
	 * @return the state the notice was left in
	 */
	public NoticeStatus deliver(Notice notice) {
		notice.setAttempts(notice.getAttempts() + 1);
		try {
			sender.send(toMessage(notice));
			notice.setStatus(NoticeStatus.SENT);
			notice.setSentAt(Instant.now(clock));
			notice.setLastError(null);
			log.info("Notice {} sent (attempt {})", notice.getId(), notice.getAttempts());
		}
		catch (EmailDeliveryException ex) {
			boolean retry = ex.retryable() && notice.getAttempts() < properties.maxAttempts();
			fail(notice, retry ? NoticeStatus.PENDING : NoticeStatus.FAILED, ex.getMessage());
		}
		catch (IllegalArgumentException | IOException ex) {
			fail(notice, NoticeStatus.FAILED, ex.getMessage());
		}
		try {
			notices.save(notice);
		}
		catch (ObjectOptimisticLockingFailureException ex) {
			log.warn("Notice {} was delivered by another run at the same time; this outcome is discarded",
					notice.getId());
		}
		return notice.getStatus();
	}

	/**
	 * Delivers every pending notice, oldest first: the retry of spec CA-04, run every
	 * {@code app.notifications.retry-delay} by the notice job.
	 *
	 * @return how many of them were sent
	 */
	public int retryPending() {
		int sent = 0;
		for (Notice notice : notices.findByStatusOrderByCreatedAtAscIdAsc(NoticeStatus.PENDING)) {
			if (deliver(notice) == NoticeStatus.SENT) {
				sent++;
			}
		}
		return sent;
	}

	/** Saves the failure; the reason is the provider's, never the e-mail body. */
	private static void fail(Notice notice, NoticeStatus status, String reason) {
		String error = reason == null ? "Unknown error" : reason;
		notice.setStatus(status);
		notice.setLastError(error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error);
		if (status == NoticeStatus.FAILED) {
			log.error("Notice {} failed after {} attempt(s): {}", notice.getId(), notice.getAttempts(), error);
		}
		else {
			log.warn("Notice {} not sent (attempt {}), will be retried: {}", notice.getId(), notice.getAttempts(),
					error);
		}
	}

	/** The e-mail of a notice, exactly as it was rendered when it was recorded. */
	private static EmailMessage toMessage(Notice notice) throws IOException {
		return new EmailMessage(split(notice.getRecipients()), split(notice.getCc()), notice.getSubject(),
				notice.getHtml(), notice.getTextBody(), attachments(notice.getAttachments()), "notice-" + notice.getId());
	}

	/** The files named in {@code notice.attachments}, read from the classpath. */
	private static List<EmailAttachment> attachments(String names) throws IOException {
		List<EmailAttachment> files = new ArrayList<>();
		for (String name : split(names)) {
			ClassPathResource resource = new ClassPathResource(ATTACHMENTS_FOLDER + name);
			if (!resource.exists()) {
				throw new IOException("Attachment not found: " + name);
			}
			String contentType = MediaTypeFactory.getMediaType(name).orElse(MediaType.APPLICATION_OCTET_STREAM).toString();
			try (InputStream content = resource.getInputStream()) {
				files.add(new EmailAttachment(name, contentType, content.readAllBytes()));
			}
		}
		return files;
	}

	/** A comma-separated column as a list; empty when the column is empty. */
	private static List<String> split(String values) {
		if (values == null || values.isBlank()) {
			return List.of();
		}
		return Arrays.stream(values.split(",")).map(String::strip).filter(value -> !value.isEmpty()).toList();
	}

}
