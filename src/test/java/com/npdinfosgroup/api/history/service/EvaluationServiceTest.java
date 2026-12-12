package com.npdinfosgroup.api.history.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.history.service.validator.EvaluationRequestValidator;
import com.npdinfosgroup.api.planner.dto.response.CodeLabel;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.ResourceUpdateService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Logging an evaluation (SCRUM-249): the kind the system decides, today's date in Bogotá, the author, the
 * trimmed texts, the Talent Review copied to the collaborator, and the checks before anything is saved
 * (CA-01, CA-03, CA-04, CA-06, CA-07, CA-10).
 */
class EvaluationServiceTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	/** 7 Dec 2026, 21:30 in Bogotá: already 8 Dec in UTC. */
	private static final Instant NOW = LocalDate.of(2026, 12, 7).atTime(21, 30).atZone(BOGOTA).toInstant();

	private static final long EMPLOYEE = 7L;

	private static final short LEADER = 2;

	private static final String ACTOR = "operations-administrator.user";

	private final HistoryEntryRepository repository = mock();

	private final ResourceQueryService queries = mock();

	private final CatalogService catalogs = mock();

	private final ResourceUpdateService resources = mock();

	private final ResourceResponse collaborator = mock();

	private EvaluationService service;

	/** An active collaborator on probation, an active Talent Review 2, and a repository that gives an id. */
	@BeforeEach
	void setUp() {
		service = new EvaluationService(
				new HistoryEntryLogger(repository, queries, new TimelineMapper(), Clock.fixed(NOW, BOGOTA)),
				new EvaluationRequestValidator(catalogs), repository, catalogs, resources);
		when(queries.get(EMPLOYEE)).thenReturn(collaborator);
		when(collaborator.status()).thenReturn(new CodeLabel("ACTIVO", "Activo"));
		when(collaborator.onProbation()).thenReturn(true);
		when(catalogs.findActive(Catalog.TALENT_REVIEWS, LEADER)).thenReturn(Optional.of(true));
		when(catalogs.names(Catalog.TALENT_REVIEWS)).thenReturn(Map.of(2L, "Futuro líder"));
		when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
			HistoryEntry entry = invocation.getArgument(0);
			entry.setId(61L);
			entry.setCreatedAt(NOW);
			return entry;
		});
	}

	/** The row has the Bogotá day, the trimmed texts and the author; the card names the Talent Review. */
	@Test
	void savesTheEvaluationAndCopiesItsTalentReview() {
		TimelineEntryResponse card = service.log(new LogEvaluationCommand(EMPLOYEE, LEADER, new BigDecimal("4"),
				" Se adaptó rápido. ", " Coordinación de QA ", ACTOR));

		HistoryEntry entry = saved();
		assertThat(entry.getType()).isEqualTo(HistoryEntryType.EVALUATION);
		assertThat(entry.getEventDate()).isEqualTo(LocalDate.of(2026, 12, 7));
		assertThat(entry.getTalentReviewId()).isEqualTo(LEADER);
		assertThat(entry.getRating()).isEqualTo((short) 4);
		assertThat(entry.getDescription()).isEqualTo("Se adaptó rápido.");
		assertThat(entry.getFeedbackSource()).isEqualTo("Coordinación de QA");
		assertThat(entry.getCreatedBy()).isEqualTo(ACTOR);
		assertThat(card.evaluation().talentReview()).isEqualTo(new IdName(2, "Futuro líder"));
		verify(resources).updateTalentReview(EMPLOYEE, LEADER, ACTOR);
	}

	/**
	 * Probation only for the first evaluation of a person on probation; additional in any other case.
	 *
	 * @param onProbation whether the collaborator is on probation
	 * @param probationDone whether a probation evaluation exists
	 * @param kind the kind expected
	 */
	@ParameterizedTest
	@CsvSource({ "true, false, PROBATION", "true, true, ADDITIONAL", "false, false, ADDITIONAL",
			"false, true, ADDITIONAL" })
	void decidesTheKind(boolean onProbation, boolean probationDone, EvaluationKind kind) {
		when(collaborator.onProbation()).thenReturn(onProbation);
		when(repository.existsByEmployeeIdAndTypeAndEvaluationKind(EMPLOYEE, HistoryEntryType.EVALUATION,
				EvaluationKind.PROBATION)).thenReturn(probationDone);

		service.log(command());

		assertThat(saved().getEvaluationKind()).isEqualTo(kind);
	}

	/** An unknown collaborator is a 404 before the fields are read, and nothing is saved. */
	@Test
	void rejectsAnUnknownCollaboratorFirst() {
		when(queries.get(EMPLOYEE)).thenThrow(new NotFoundException(EMPLOYEE));

		assertThatExceptionOfType(NotFoundException.class).isThrownBy(
				() -> service.log(new LogEvaluationCommand(EMPLOYEE, null, null, null, null, ACTOR)));
		assertNothingSaved();
	}

	/** A collaborator on Baja gets nothing, even with invalid fields. */
	@Test
	void rejectsACollaboratorOnBaja() {
		when(collaborator.status()).thenReturn(new CodeLabel("BAJA", "Baja"));

		assertThatExceptionOfType(ApiException.class)
			.isThrownBy(() -> service.log(new LogEvaluationCommand(EMPLOYEE, null, null, null, null, ACTOR)))
			.satisfies(ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.COLLABORATOR_TERMINATED));
		assertNothingSaved();
	}

	/** Invalid fields are a validation error and nothing is saved. */
	@Test
	void savesNothingWithInvalidFields() {
		assertThatExceptionOfType(ValidationException.class).isThrownBy(
				() -> service.log(new LogEvaluationCommand(EMPLOYEE, LEADER, new BigDecimal("4.5"), null, null, ACTOR)));
		assertNothingSaved();
	}

	/** Another probation evaluation saved meanwhile is a concurrent change; the Talent Review is not copied. */
	@Test
	void turnsTheIndexViolationIntoAConflict() {
		doThrow(violation("duplicate key value violates unique constraint \"history_entry_one_probation\""))
			.when(repository)
			.saveAndFlush(any());

		assertThatExceptionOfType(ApiException.class).isThrownBy(() -> service.log(command()))
			.satisfies(ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION));
		verify(resources, never()).updateTalentReview(anyLong(), anyShort(), any());
	}

	/** Any other violation is not expected and goes on unchanged. */
	@Test
	void rethrowsOtherViolations() {
		DataIntegrityViolationException other = violation("violates check constraint \"history_entry_evaluation\"");
		doThrow(other).when(repository).saveAndFlush(any());

		assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> service.log(command()))
			.isSameAs(other);
	}

	private HistoryEntry saved() {
		ArgumentCaptor<HistoryEntry> saved = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(repository).saveAndFlush(saved.capture());
		return saved.getValue();
	}

	private void assertNothingSaved() {
		verify(repository, never()).saveAndFlush(any());
		verify(resources, never()).updateTalentReview(anyLong(), anyShort(), any());
	}

	private static DataIntegrityViolationException violation(String message) {
		return new DataIntegrityViolationException("could not execute statement", new SQLException(message));
	}

	private static LogEvaluationCommand command() {
		return new LogEvaluationCommand(EMPLOYEE, LEADER, new BigDecimal("3"), null, null, ACTOR);
	}

}
