package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.dto.RenderedEmail;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRun;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRunId;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.JobRunRepository;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The run of a day (SCRUM-27 spec CA-01, CA-02), with the rules, the repositories and the delivery
 * mocked: the day claimed once, each notice recorded once and delivered, and one broken rule not stopping
 * the others.
 */
class NoticeRunServiceTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

	private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");

	private static final JobRunId DAY = new JobRunId(NoticeRunService.DAILY_JOB, TODAY);

	private final NoticeRepository notices = mock(NoticeRepository.class);

	private final JobRunRepository runs = mock(JobRunRepository.class);

	private final NoticeEmailRenderer renderer = mock(NoticeEmailRenderer.class);

	private final NoticeDeliveryService delivery = mock(NoticeDeliveryService.class);

	private final NoticeRule contracts = mock(NoticeRule.class);

	private final NoticeRule probation = mock(NoticeRule.class);

	private final NoticeRunService service = new NoticeRunService(List.of(contracts, probation), notices, runs,
			renderer, delivery, Clock.fixed(NOW, ZoneId.of("America/Bogota")));

	@BeforeEach
	void stubCollaborators() {
		when(contracts.type()).thenReturn(NoticeType.CLIENT_CONTRACT_END);
		when(probation.type()).thenReturn(NoticeType.PROBATION_END);
		when(renderer.render(any(NoticeContent.class))).thenReturn(new RenderedEmail("<p>html</p>", "text"));
		when(notices.saveAndFlush(any(Notice.class))).thenAnswer(call -> call.getArgument(0));
		when(delivery.deliver(any(Notice.class))).thenReturn(NoticeStatus.SENT);
		JobRun claimed = new JobRun();
		claimed.setId(DAY);
		when(runs.findById(DAY)).thenReturn(Optional.of(claimed));
	}

	/** A due notice is recorded with its rendered e-mail and delivered; the day is finished with the count. */
	@Test
	void recordsAndDeliversWhatIsDue() {
		when(contracts.dueOn(TODAY)).thenReturn(List.of(candidate("project:12", List.of("evaluacion.pdf"))));

		NoticeRunResult result = service.run(TODAY);

		assertThat(result).isEqualTo(new NoticeRunResult(1, 1, 0, 0));
		ArgumentCaptor<Notice> recorded = ArgumentCaptor.forClass(Notice.class);
		verify(notices).saveAndFlush(recorded.capture());
		Notice notice = recorded.getValue();
		assertThat(notice.getType()).isEqualTo(NoticeType.CLIENT_CONTRACT_END);
		assertThat(notice.getRecipients()).isEqualTo("ventas@infosgroup.com,lider@infosgroup.com");
		assertThat(notice.getCc()).isEqualTo("operaciones@infosgroup.com");
		assertThat(notice.getAttachments()).isEqualTo("evaluacion.pdf");
		assertThat(notice.getHtml()).isEqualTo("<p>html</p>");
		assertThat(notice.getStatus()).isEqualTo(NoticeStatus.PENDING);
		assertThat(notice.getCreatedAt()).isEqualTo(NOW);
		ArgumentCaptor<JobRun> finished = ArgumentCaptor.forClass(JobRun.class);
		verify(runs).save(finished.capture());
		assertThat(finished.getValue().getNotices()).isEqualTo(1);
		assertThat(finished.getValue().getFinishedAt()).isEqualTo(NOW);
	}

	/** A day already claimed is not run again (spec CA-02). */
	@Test
	void doesNotRunAClaimedDayAgain() {
		when(runs.existsById(DAY)).thenReturn(true);

		assertThat(service.run(TODAY)).isEqualTo(NoticeRunResult.NOTHING);
		verify(contracts, never()).dueOn(any());
	}

	/** Another instance claimed the day between the check and the save: this one stops. */
	@Test
	void stopsWhenAnotherInstanceClaimsTheDayFirst() {
		when(runs.saveAndFlush(any(JobRun.class))).thenThrow(new DataIntegrityViolationException("job_run_pk"));

		assertThat(service.run(TODAY)).isEqualTo(NoticeRunResult.NOTHING);
		verify(contracts, never()).dueOn(any());
	}

	/** A notice already in the log, or recorded by a concurrent run, is not sent again. */
	@Test
	void skipsNoticesAlreadyRecorded() {
		when(contracts.dueOn(TODAY)).thenReturn(List.of(candidate("project:12", List.of())));
		when(probation.dueOn(TODAY)).thenReturn(List.of(candidate("employee:45", List.of())));
		when(notices.existsByTypeAndSubjectKeyAndDueDateAndStep(NoticeType.CLIENT_CONTRACT_END, "project:12",
				TODAY.plusDays(30), 1))
			.thenReturn(true);
		when(notices.saveAndFlush(any(Notice.class))).thenThrow(new DataIntegrityViolationException("notice_uk"));

		assertThat(service.runNow(TODAY)).isEqualTo(NoticeRunResult.NOTHING);
		verify(delivery, never()).deliver(any());
	}

	/** A broken rule is logged and the other rules still send their notices; outcomes are counted. */
	@Test
	void oneBrokenRuleDoesNotStopTheOthers() {
		when(contracts.dueOn(TODAY)).thenThrow(new IllegalStateException("bad data"));
		when(probation.dueOn(TODAY))
			.thenReturn(List.of(candidate("employee:45", List.of()), candidate("employee:46", List.of())));
		when(delivery.deliver(any(Notice.class))).thenReturn(NoticeStatus.PENDING, NoticeStatus.FAILED);

		assertThat(service.runNow(TODAY)).isEqualTo(new NoticeRunResult(2, 0, 1, 1));
	}

	/** The manual run does not claim the day, and the catch-up asks whether it was claimed. */
	@Test
	void manualRunDoesNotClaimTheDay() {
		when(runs.existsById(DAY)).thenReturn(true);

		service.runNow(TODAY);

		verify(runs, never()).saveAndFlush(any(JobRun.class));
		assertThat(service.ranOn(TODAY)).isTrue();
	}

	private static NoticeCandidate candidate(String subjectKey, List<String> attachments) {
		return new NoticeCandidate(subjectKey, TODAY.plusDays(30), 1,
				List.of("ventas@infosgroup.com", "lider@infosgroup.com"), List.of("operaciones@infosgroup.com"),
				"Contratos por vencer", new NoticeContent("Contratos por vencer", null, null, null, null, null),
				attachments);
	}

}
