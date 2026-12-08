package com.npdinfosgroup.api.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.LocalDate;
import java.time.ZoneId;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.dto.request.LogIncidentCommand;
import com.npdinfosgroup.api.history.dto.request.TimelineCriteria;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.IncidentService;
import com.npdinfosgroup.api.history.service.TimelineQueryService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Logging an incident against a real PostgreSQL (SCRUM-251): the stored row with its codes, the moment the
 * database gives it, the Baja rule on the current status, and the incident seen by the timeline and the
 * summary.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class IncidentIntegrationTest {

	private static final String ACTOR = "operations-administrator.user";

	@Autowired
	private IncidentService service;

	@Autowired
	private TimelineQueryService timeline;

	@Autowired
	private HistoryEntryRepository repository;

	@Autowired
	private JdbcClient jdbc;

	private long employeeId;

	/** An active collaborator hired in 2024. */
	@BeforeEach
	void createCollaborator() {
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('IC Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES ('IC-1', 'IC Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2024-11-04', (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""")
			.param("position", positionId)
			.query(Long.class)
			.single();
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code = 'IC-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'IC Analista'").update();
	}

	/** The row is an incident of today, with its codes and the author; the response has the stored moment. */
	@Test
	void storesTheIncident() {
		TimelineEntryResponse response = service.log(command());

		HistoryEntry stored = repository.findById(response.id()).orElseThrow();
		assertThat(stored.getType()).isEqualTo(HistoryEntryType.INCIDENT);
		assertThat(stored.getEmployeeId()).isEqualTo(employeeId);
		assertThat(stored.getEventDate()).isEqualTo(LocalDate.now(ZoneId.of("America/Bogota")));
		assertThat(stored.getIncidentType()).isEqualTo(IncidentType.ATTENDANCE);
		assertThat(stored.getIncidentSeverity()).isEqualTo(IncidentSeverity.MEDIUM);
		assertThat(stored.getCreatedBy()).isEqualTo(ACTOR);
		assertThat(response.loggedAt()).isNotNull().isEqualTo(stored.getCreatedAt());
		assertThat(jdbc.sql("SELECT incident_type FROM history_entry WHERE id = :id")
			.param("id", response.id())
			.query(String.class)
			.single()).isEqualTo("ATTENDANCE");
	}

	/** A collaborator on Baja gets nothing; back to Activo, the incident is accepted. */
	@Test
	void appliesTheBajaRuleOnTheCurrentStatus() {
		setStatus("BAJA");
		assertThatExceptionOfType(ApiException.class).isThrownBy(() -> service.log(command()))
			.satisfies(ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.COLLABORATOR_TERMINATED));
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();

		setStatus("ACTIVO");
		assertThat(service.log(command()).id()).isPositive();
	}

	/** The incident shows in the timeline, its counts and the summary, with no change to the reading side. */
	@Test
	void showsInTheTimelineAndTheSummary() {
		long id = service.log(command()).id();

		TimelineResponse page = timeline.findTimeline(employeeId, new TimelineCriteria(null, null, null),
				PageRequest.of(0, 25));
		assertThat(page.items()).extracting(TimelineEntryResponse::id).contains(id);
		assertThat(page.counts().incident()).isEqualTo(1);
		TimelineSummaryResponse summary = timeline.findSummary(employeeId);
		assertThat(summary.incidents().total()).isEqualTo(1);
		assertThat(summary.incidents().lastSeverity()).isEqualTo(IncidentSeverity.MEDIUM);
	}

	/** The database refuses an incident without type even if the validator were bypassed. */
	@Test
	void keepsTheDatabaseCheckAsSecondGuard() {
		HistoryEntry entry = HistoryEntryFixture.incident(employeeId, LocalDate.now(), IncidentSeverity.LOW);
		entry.setIncidentType(null);

		assertThatExceptionOfType(DataIntegrityViolationException.class)
			.isThrownBy(() -> repository.saveAndFlush(entry));
	}

	private void setStatus(String code) {
		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = :code) WHERE id = :id")
			.param("code", code)
			.param("id", employeeId)
			.update();
	}

	private LogIncidentCommand command() {
		return new LogIncidentCommand(employeeId, "Ausencia sin aviso", "ATTENDANCE", "MEDIUM",
				"Se acordó avisar al líder y al contacto del cliente ante cualquier ausencia.", ACTOR);
	}

}
