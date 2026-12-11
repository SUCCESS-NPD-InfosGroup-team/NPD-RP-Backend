package com.npdinfosgroup.api.history.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import com.npdinfosgroup.api.history.HistoryEntryFixture;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.planner.dto.response.CodeLabel;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import org.junit.jupiter.api.Test;

/**
 * What SCRUM-249 adds to the shared logging steps: the collaborator's record given back to the caller, and
 * the Talent Review named in the card of a saved evaluation.
 */
class HistoryEntryLoggerTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	private static final Instant NOW = LocalDate.of(2026, 12, 7).atTime(9, 0).atZone(BOGOTA).toInstant();

	private final HistoryEntryRepository repository = mock();

	private final ResourceQueryService resources = mock();

	private final HistoryEntryLogger logger = new HistoryEntryLogger(repository, resources, new TimelineMapper(),
			Clock.fixed(NOW, BOGOTA));

	/** A collaborator who can receive entries is given back, so the caller does not read it again. */
	@Test
	void givesBackTheCollaborator() {
		ResourceResponse collaborator = mock();
		when(collaborator.status()).thenReturn(new CodeLabel("ACTIVO", "Activo"));
		when(resources.get(7L)).thenReturn(collaborator);

		assertThat(logger.requireLoggable(7L)).isSameAs(collaborator);
	}

	/** The evaluation is dated today and its card has the name of its Talent Review. */
	@Test
	void namesTheTalentReviewOfASavedEvaluation() {
		when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
			HistoryEntry entry = invocation.getArgument(0);
			entry.setId(61L);
			entry.setCreatedAt(NOW);
			return entry;
		});
		HistoryEntry evaluation = HistoryEntryFixture.evaluation(7L, null, EvaluationKind.PROBATION, (short) 2, 4);

		TimelineEntryResponse card = logger.save(evaluation, Map.of(2L, "Futuro líder"));

		assertThat(evaluation.getEventDate()).isEqualTo(LocalDate.of(2026, 12, 7));
		assertThat(card.evaluation().talentReview()).isEqualTo(new IdName(2, "Futuro líder"));
	}

}
