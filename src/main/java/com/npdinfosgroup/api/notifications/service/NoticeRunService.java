package com.npdinfosgroup.api.notifications.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.dto.RenderedEmail;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRun;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRunId;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.repository.JobRunRepository;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Runs the e-mail notices of a day ({@code docs/specs/SCRUM-27/design.md}, overview and Decision 3): asks
 * every {@link NoticeRule} what is due, records each new notice in the log once, and delivers it.
 * <p>
 * Each notice is recorded in its own transaction (the repository's), so a duplicate never rolls back the
 * others, and the e-mails are sent outside any transaction.
 */
@Service
public class NoticeRunService {

	private static final Logger log = LoggerFactory.getLogger(NoticeRunService.class);

	/** Name of the daily run in {@code job_run}. */
	static final String DAILY_JOB = "daily-notices";

	private final List<NoticeRule> rules;

	private final NoticeRepository notices;

	private final JobRunRepository runs;

	private final NoticeEmailRenderer renderer;

	private final NoticeDeliveryService delivery;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param rules every notice rule of the application, one per notice story
	 * @param notices the notifications log
	 * @param runs the days already run
	 * @param renderer the shared layout of the e-mails (SCRUM-28)
	 * @param delivery sends a recorded notice and saves the outcome
	 * @param clock the application clock, for the record times
	 */
	NoticeRunService(List<NoticeRule> rules, NoticeRepository notices, JobRunRepository runs,
			NoticeEmailRenderer renderer, NoticeDeliveryService delivery, Clock clock) {
		this.rules = List.copyOf(rules);
		this.notices = notices;
		this.runs = runs;
		this.renderer = renderer;
		this.delivery = delivery;
		this.clock = clock;
	}

	/**
	 * The daily run (spec CA-01): claims the day, then records and delivers what is due. A day already
	 * claimed, by an earlier run or by another instance at the same time, is not run again (spec CA-02).
	 *
	 * @param today the day of the run, in the business time zone
	 * @return what the run did; {@link NoticeRunResult#NOTHING} if the day was already claimed
	 */
	public NoticeRunResult run(LocalDate today) {
		JobRunId day = new JobRunId(DAILY_JOB, today);
		if (!claim(day)) {
			log.info("Notices of {} already ran; nothing to do", today);
			return NoticeRunResult.NOTHING;
		}
		NoticeRunResult result = runNow(today);
		JobRun run = runs.findById(day).orElseThrow();
		run.setFinishedAt(Instant.now(clock));
		run.setNotices(result.recorded());
		runs.save(run);
		return result;
	}

	/**
	 * Records and delivers what is due on a day without claiming it: the manual run of the tests (design
	 * Decision 5). The unique key of the log still prevents sending a notice twice.
	 *
	 * @param day the day to run as
	 * @return what the run did
	 */
	public NoticeRunResult runNow(LocalDate day) {
		List<Notice> recorded = new ArrayList<>();
		for (NoticeRule rule : rules) {
			try {
				for (NoticeCandidate candidate : rule.dueOn(day)) {
					record(rule, candidate).ifPresent(recorded::add);
				}
			}
			catch (RuntimeException ex) {
				// One broken rule must not stop the notices of the others
				log.error("Notice rule {} failed on {}", rule.type(), day, ex);
			}
		}
		int sent = 0;
		int pending = 0;
		int failed = 0;
		for (Notice notice : recorded) {
			NoticeStatus status = delivery.deliver(notice);
			switch (status) {
				case SENT -> sent++;
				case PENDING -> pending++;
				case FAILED -> failed++;
			}
		}
		log.info("Notices of {}: {} recorded, {} sent, {} pending, {} failed", day, recorded.size(), sent, pending,
				failed);
		return new NoticeRunResult(recorded.size(), sent, pending, failed);
	}

	/**
	 * Whether the daily run of a day already happened, for the catch-up at startup (design Decision 4).
	 *
	 * @param day the day
	 * @return {@code true} if the day was claimed
	 */
	public boolean ranOn(LocalDate day) {
		return runs.existsById(new JobRunId(DAILY_JOB, day));
	}

	/** Saves the day in job_run; false if it was already there or another run saved it first. */
	private boolean claim(JobRunId day) {
		if (runs.existsById(day)) {
			return false;
		}
		JobRun run = new JobRun();
		run.setId(day);
		run.setStartedAt(Instant.now(clock));
		try {
			runs.saveAndFlush(run);
			return true;
		}
		catch (DataIntegrityViolationException ex) {
			return false;
		}
	}

	/** Records a candidate once; empty if it already was, before or by a concurrent run. */
	private Optional<Notice> record(NoticeRule rule, NoticeCandidate candidate) {
		if (notices.existsByTypeAndSubjectKeyAndDueDateAndStep(rule.type(), candidate.subjectKey(),
				candidate.dueDate(), candidate.step())) {
			return Optional.empty();
		}
		RenderedEmail email = renderer.render(candidate.content());
		Notice notice = new Notice();
		notice.setType(rule.type());
		notice.setSubjectKey(candidate.subjectKey());
		notice.setDueDate(candidate.dueDate());
		notice.setStep(candidate.step());
		notice.setRecipients(String.join(",", candidate.to()));
		notice.setCc(candidate.cc().isEmpty() ? null : String.join(",", candidate.cc()));
		notice.setSubject(candidate.subject());
		notice.setHtml(email.html());
		notice.setTextBody(email.text());
		notice.setAttachments(candidate.attachments().isEmpty() ? null : String.join(",", candidate.attachments()));
		notice.setStatus(NoticeStatus.PENDING);
		notice.setAttempts(0);
		notice.setCreatedAt(Instant.now(clock));
		try {
			return Optional.of(notices.saveAndFlush(notice));
		}
		catch (DataIntegrityViolationException ex) {
			log.info("Notice {} {} {} step {} already recorded by another run", rule.type(), candidate.subjectKey(),
					candidate.dueDate(), candidate.step());
			return Optional.empty();
		}
	}

}
