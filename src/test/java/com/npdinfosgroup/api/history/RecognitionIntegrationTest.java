package com.npdinfosgroup.api.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.dto.request.LogRecognitionCommand;
import com.npdinfosgroup.api.history.dto.request.TimelineCriteria;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.RecognitionService;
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
 * Logging a recognition against a real PostgreSQL (SCRUM-196): the stored row, the moment the database
 * gives it, the Baja rule on the current status, and the recognition seen by the timeline.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RecognitionIntegrationTest {

	private static final String ACTOR = "operations-administrator.user";

	@Autowired
	private RecognitionService service;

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
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('RC Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES ('RC-1', 'RC Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2024-11-04', (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""")
			.param("position", positionId)
			.query(Long.class)
			.single();
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code = 'RC-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'RC Analista'").update();
	}

	/** The row is a recognition of today, with the author, and the response carries the stored moment. */
	@Test
	void storesTheRecognition() {
		TimelineEntryResponse response = service.log(command());

		HistoryEntry stored = repository.findById(response.id()).orElseThrow();
		assertThat(stored.getType()).isEqualTo(HistoryEntryType.RECOGNITION);
		assertThat(stored.getEmployeeId()).isEqualTo(employeeId);
		assertThat(stored.getEventDate()).isEqualTo(LocalDate.now(ZoneId.of("America/Bogota")));
		assertThat(stored.getTitle()).isEqualTo("Reconocimiento de Banesco");
		assertThat(stored.getCreatedBy()).isEqualTo(ACTOR);
		assertThat(response.loggedAt()).isNotNull().isEqualTo(stored.getCreatedAt());
		assertThat(response.loggedAt()).isBefore(Instant.now().plusSeconds(1));
	}

	/** A collaborator on Baja gets nothing; back to Activo, the recognition is accepted. */
	@Test
	void appliesTheBajaRuleOnTheCurrentStatus() {
		setStatus("BAJA");
		assertThatExceptionOfType(ApiException.class).isThrownBy(() -> service.log(command()))
			.satisfies(ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.COLLABORATOR_TERMINATED));
		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();

		setStatus("ACTIVO");
		assertThat(service.log(command()).id()).isPositive();
	}

	/** The recognition shows in the timeline and in its counts, with no change to the reading side. */
	@Test
	void showsInTheTimeline() {
		long id = service.log(command()).id();

		TimelineResponse page = timeline.findTimeline(employeeId, new TimelineCriteria(null, null, null),
				PageRequest.of(0, 25));
		assertThat(page.items()).extracting(TimelineEntryResponse::id).contains(id);
		assertThat(page.counts().recognition()).isEqualTo(1);
	}

	/** The database refuses a recognition without description even if the validator were bypassed. */
	@Test
	void keepsTheDatabaseCheckAsSecondGuard() {
		HistoryEntry entry = HistoryEntryFixture.recognition(employeeId, LocalDate.now());
		entry.setDescription(null);

		assertThatExceptionOfType(DataIntegrityViolationException.class)
			.isThrownBy(() -> repository.saveAndFlush(entry));
	}

	private void setStatus(String code) {
		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = :code) WHERE id = :id")
			.param("code", code)
			.param("id", employeeId)
			.update();
	}

	private LogRecognitionCommand command() {
		return new LogRecognitionCommand(employeeId, "Reconocimiento de Banesco",
				"El cliente destacó su trabajo en la salida a producción.", ACTOR);
	}

}
