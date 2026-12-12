package com.npdinfosgroup.api.history.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.npdinfosgroup.api.history.dto.request.LogIncidentCommand;
import com.npdinfosgroup.api.history.dto.response.IncidentDetail;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.history.service.validator.IncidentRequestValidator;
import com.npdinfosgroup.api.planner.dto.response.CodeLabel;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Logging an incident (SCRUM-251): today's date in Bogotá, the author, the trimmed texts and the codes, and
 * the collaborator checks before anything is saved (CA-01, CA-03, CA-06, CA-07).
 */
class IncidentServiceTest {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

	/** 7 Dec 2026, 21:30 in Bogotá: already 8 Dec in UTC. */
	private static final Instant NOW = LocalDate.of(2026, 12, 7).atTime(21, 30).atZone(BOGOTA).toInstant();

	private static final long EMPLOYEE = 7L;

	private static final String ACTOR = "operations-administrator.user";

	private final HistoryEntryRepository repository = mock();

	private final ResourceQueryService resources = mock();

	private final ResourceResponse collaborator = mock();

	private IncidentService service;

	/** An active collaborator; the repository gives the row an id and the moment it was logged. */
	@BeforeEach
	void setUp() {
		service = new IncidentService(
				new HistoryEntryLogger(repository, resources, new TimelineMapper(), Clock.fixed(NOW, BOGOTA)),
				new IncidentRequestValidator());
		when(resources.get(EMPLOYEE)).thenReturn(collaborator);
		givenStatus("ACTIVO");
		when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
			HistoryEntry entry = invocation.getArgument(0);
			entry.setId(42L);
			entry.setCreatedAt(NOW);
			return entry;
		});
	}

	/** The row has the type, the Bogotá day (not the UTC one), the trimmed texts, the codes and the author. */
	@Test
	void savesTheIncidentWithTodaysDateAndTheAuthor() {
		service.log(new LogIncidentCommand(EMPLOYEE, " Ausencia sin aviso ", "ATTENDANCE", "MEDIUM",
				"Se acordó avisar al líder. ", ACTOR));

		ArgumentCaptor<HistoryEntry> saved = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(repository).saveAndFlush(saved.capture());
		HistoryEntry entry = saved.getValue();
		assertThat(entry.getEmployeeId()).isEqualTo(EMPLOYEE);
		assertThat(entry.getType()).isEqualTo(HistoryEntryType.INCIDENT);
		assertThat(entry.getEventDate()).isEqualTo(LocalDate.of(2026, 12, 7));
		assertThat(entry.getTitle()).isEqualTo("Ausencia sin aviso");
		assertThat(entry.getIncidentType()).isEqualTo(IncidentType.ATTENDANCE);
		assertThat(entry.getIncidentSeverity()).isEqualTo(IncidentSeverity.MEDIUM);
		assertThat(entry.getDescription()).isEqualTo("Se acordó avisar al líder.");
		assertThat(entry.getCreatedBy()).isEqualTo(ACTOR);
	}

	/** The response is the card the timeline would return, with the incident detail and when it was logged. */
	@Test
	void returnsTheSavedEntryAsATimelineCard() {
		TimelineEntryResponse response = service.log(command("OTHER", "Uso indebido del equipo del cliente."));

		assertThat(response.id()).isEqualTo(42L);
		assertThat(response.type()).isEqualTo(HistoryEntryType.INCIDENT);
		assertThat(response.date()).isEqualTo(LocalDate.of(2026, 12, 7));
		assertThat(response.title()).isEqualTo("Incidente");
		assertThat(response.loggedBy()).isEqualTo(ACTOR);
		assertThat(response.loggedAt()).isEqualTo(NOW);
		assertThat(response.incident()).isEqualTo(new IncidentDetail(IncidentType.OTHER, IncidentSeverity.HIGH));
		assertThat(response.evaluation()).isNull();
		assertThat(response.roleChange()).isNull();
	}

	/** An unknown collaborator is a 404, before the fields are checked, and nothing is saved. */
	@Test
	void refusesAnUnknownCollaboratorFirst() {
		when(resources.get(EMPLOYEE)).thenThrow(new NotFoundException(EMPLOYEE));

		assertThatExceptionOfType(NotFoundException.class).isThrownBy(() -> service.log(command(null, " ")));
		verify(repository, never()).saveAndFlush(any());
	}

	/** A collaborator on Baja is a 409, even with invalid fields, and nothing is saved. */
	@Test
	void refusesACollaboratorOnBajaBeforeTheFields() {
		givenStatus("BAJA");

		assertThatExceptionOfType(ApiException.class).isThrownBy(() -> service.log(command(null, " ")))
			.satisfies(ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.COLLABORATOR_TERMINATED));
		verify(repository, never()).saveAndFlush(any());
	}

	/** A collaborator on Licencia can receive incidents. */
	@Test
	void acceptsACollaboratorOnLeave() {
		givenStatus("LICENCIA");

		assertThat(service.log(command("CONDUCT", "Trato inadecuado.")).id()).isEqualTo(42L);
	}

	/** Invalid fields are a validation error and nothing is saved. */
	@Test
	void refusesInvalidFields() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> service.log(command("Asistencia", "Llegó tarde.")));
		verify(repository, never()).saveAndFlush(any());
	}

	/** A database failure is not swallowed: the transaction rolls back and the handler answers 503. */
	@Test
	void propagatesASaveFailure() {
		doThrow(new DataAccessResourceFailureException("down")).when(repository).saveAndFlush(any());

		assertThatExceptionOfType(DataAccessResourceFailureException.class)
			.isThrownBy(() -> service.log(command("WORK_QUALITY", "Errores en la regresión.")));
	}

	private void givenStatus(String code) {
		when(collaborator.status()).thenReturn(new CodeLabel(code, code));
	}

	private static LogIncidentCommand command(String type, String description) {
		return new LogIncidentCommand(EMPLOYEE, "Incidente", type, "HIGH", description, ACTOR);
	}

}
