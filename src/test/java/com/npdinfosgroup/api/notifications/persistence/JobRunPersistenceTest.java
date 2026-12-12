package com.npdinfosgroup.api.notifications.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRun;
import com.npdinfosgroup.api.notifications.persistence.entity.JobRunId;
import com.npdinfosgroup.api.notifications.persistence.repository.JobRunRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The run record against a real PostgreSQL (SCRUM-27 design, Decision 3): a job claims a day once, even
 * though its id is assigned.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class JobRunPersistenceTest {

	private static final JobRunId TODAY = new JobRunId("daily-notices", LocalDate.of(2026, 12, 16));

	private static final Instant STARTED = Instant.parse("2026-12-16T12:00:00Z");

	@Autowired
	private JobRunRepository runs;

	/** Leaves the table empty for the next test. */
	@AfterEach
	void cleanUp() {
		runs.deleteAll();
	}

	/** A second claim of the same day fails instead of overwriting the first one. */
	@Test
	void claimsADayOnce() {
		runs.saveAndFlush(run());
		JobRun again = run();

		assertThat(runs.existsById(TODAY)).isTrue();
		assertThatThrownBy(() -> runs.saveAndFlush(again)).isInstanceOf(DataIntegrityViolationException.class);
	}

	/** A claimed day read back is updated, not inserted again, when the run finishes. */
	@Test
	void finishesAClaimedDay() {
		runs.saveAndFlush(run());
		JobRun claimed = runs.findById(TODAY).orElseThrow();
		claimed.setFinishedAt(STARTED.plusSeconds(5));
		claimed.setNotices(3);
		runs.saveAndFlush(claimed);

		assertThat(runs.findById(TODAY).orElseThrow().getNotices()).isEqualTo(3);
	}

	private static JobRun run() {
		JobRun run = new JobRun();
		run.setId(TODAY);
		run.setStartedAt(STARTED);
		return run;
	}

}
