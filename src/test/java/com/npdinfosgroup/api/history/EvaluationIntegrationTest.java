package com.npdinfosgroup.api.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.EvaluationService;
import com.npdinfosgroup.api.history.service.TimelineQueryService;
import com.npdinfosgroup.api.planner.service.ResourceUpdateService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Logging an evaluation against a real PostgreSQL (SCRUM-249): the stored row and its kind, the
 * collaborator's Talent Review updated in the same transaction, and the evaluation seen by the
 * timeline summary.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EvaluationIntegrationTest {

	private static final String ACTOR = "operations-administrator.user";

	@Autowired
	private EvaluationService service;

	@Autowired
	private TimelineQueryService timeline;

	@Autowired
	private HistoryEntryRepository repository;

	@Autowired
	private JdbcClient jdbc;

	@MockitoSpyBean
	private ResourceUpdateService resources;

	private long employeeId;

	private short leader;

	/** An active collaborator on probation, without Talent Review result. */
	@BeforeEach
	void createCollaborator() {
		leader = jdbc.sql("SELECT id FROM talent_review WHERE code = 'FUTURO_LIDER'").query(Short.class).single();
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('EV Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, on_probation)
				VALUES ('EV-1', 'EV Ana Torres', (SELECT id FROM gender WHERE code = 'F'), :position,
				        DATE '2026-10-01', (SELECT id FROM resource_status WHERE code = 'ACTIVO'), true)
				RETURNING id""")
			.param("position", positionId)
			.query(Long.class)
			.single();
	}

	/** Deletes the rows of the test; the entries go with the employee. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM audit_log WHERE entity_type = 'employee' AND entity_id = :id")
			.param("id", employeeId)
			.update();
		jdbc.sql("DELETE FROM employee WHERE code = 'EV-1'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'EV Analista'").update();
	}

	/**
	 * The first evaluation is the probation one, the next additional; the collaborator takes the Talent Review
	 * (its audit is tested in {@code TalentReviewSyncIntegrationTest}), and the summary sees the probation
	 * evaluation done.
	 */
	@Test
	void storesTheEvaluationsAndCopiesTheTalentReview() {
		TimelineEntryResponse first = service.log(command());
		TimelineEntryResponse second = service.log(command());

		assertThat(repository.findById(first.id()).orElseThrow().getEvaluationKind())
			.isEqualTo(EvaluationKind.PROBATION);
		assertThat(second.evaluation().kind()).isEqualTo(EvaluationKind.ADDITIONAL);
		assertThat(jdbc.sql("SELECT talent_review_id FROM employee WHERE id = :id")
			.param("id", employeeId)
			.query(Short.class)
			.single()).isEqualTo(leader);
		assertThat(timeline.findSummary(employeeId).probationEvaluation().done()).isTrue();
	}

	/** If the Talent Review cannot be copied, the evaluation is not saved either. */
	@Test
	void savesNothingWhenTheTalentReviewCannotBeCopied() {
		doThrow(new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of())).when(resources)
			.updateTalentReview(anyLong(), anyShort(), any());

		assertThatExceptionOfType(ApiException.class).isThrownBy(() -> service.log(command()));

		assertThat(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId)).isEmpty();
	}

	private LogEvaluationCommand command() {
		return new LogEvaluationCommand(employeeId, leader, new BigDecimal("4"), "Se adaptó rápido al equipo.",
				"Coordinación de QA", ACTOR);
	}

}
