package com.npdinfosgroup.api.history.persistence.repository;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.evaluation;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.incident;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.initialRole;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.recognition;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.roleChange;
import static com.npdinfosgroup.api.history.persistence.query.HistoryEntrySpecifications.between;
import static com.npdinfosgroup.api.history.persistence.query.HistoryEntrySpecifications.ofEmployee;
import static com.npdinfosgroup.api.history.persistence.query.HistoryEntrySpecifications.ofType;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.history.HistoryEntryFixture;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.history.persistence.query.TypeCount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Queries of a collaborator's history (HU-05), against a real PostgreSQL.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class HistoryEntryRepositoryTest {

	private static final LocalDate FIRST = LocalDate.of(2024, 11, 4);

	private static final LocalDate LAST = LocalDate.of(2026, 8, 14);

	private static final LocalDate START_2026 = LocalDate.of(2026, 1, 1);

	private static final LocalDate END_2026 = LocalDate.of(2026, 12, 31);

	private static final Sort TIMELINE = Sort.by(Order.desc("eventDate"), Order.desc("id"));

	@Autowired
	private HistoryEntryRepository repository;

	@Autowired
	private JdbcClient jdbc;

	private long employeeId;

	private HistoryEntry sameDayFirst;

	private HistoryEntry sameDaySecond;

	/**
	 * A collaborator with nine entries of the four types over two years, two of them on the same day, and
	 * another collaborator with one evaluation.
	 */
	@BeforeEach
	void writeHistory() {
		long positionId = jdbc.sql("INSERT INTO job_position (name) VALUES ('HR Analista') RETURNING id")
			.query(Long.class)
			.single();
		employeeId = insertEmployee("HR-1", positionId);
		long otherId = insertEmployee("HR-2", positionId);
		short talentReviewId = jdbc.sql("SELECT min(id) FROM talent_review").query(Short.class).single();

		repository.save(initialRole(employeeId, FIRST, 2));
		repository.save(evaluation(employeeId, LocalDate.of(2025, 1, 28), EvaluationKind.PROBATION, talentReviewId, 3));
		repository.save(recognition(employeeId, LocalDate.of(2025, 9, 5)));
		repository.save(evaluation(employeeId, LocalDate.of(2025, 11, 14), EvaluationKind.ADDITIONAL, talentReviewId, 5));
		sameDayFirst = repository.save(incident(employeeId, LocalDate.of(2026, 2, 10), IncidentSeverity.MEDIUM));
		sameDaySecond = repository.save(recognition(employeeId, LocalDate.of(2026, 2, 10)));
		repository.save(roleChange(employeeId, LocalDate.of(2026, 3, 2), 2, 3));
		repository.save(recognition(employeeId, LocalDate.of(2026, 6, 20)));
		repository.save(evaluation(employeeId, LAST, EvaluationKind.ADDITIONAL, talentReviewId, 4));
		repository.save(evaluation(otherId, LocalDate.of(2026, 5, 5), EvaluationKind.ADDITIONAL, talentReviewId, 2));
	}

	/** Deletes the rows of the test; the entries go with their employees. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'HR-%'").update();
		jdbc.sql("DELETE FROM job_position WHERE name = 'HR Analista'").update();
	}

	/** A saved entry reads back every column, and the database sets when it was logged. */
	@Test
	void readsBackEveryColumn() {
		HistoryEntry saved = repository.findById(sameDayFirst.getId()).orElseThrow();

		assertThat(saved.getType()).isEqualTo(HistoryEntryType.INCIDENT);
		assertThat(saved.getEmployeeId()).isEqualTo(employeeId);
		assertThat(saved.getTitle()).isEqualTo("Ausencia sin aviso");
		assertThat(saved.getIncidentType()).isEqualTo(IncidentType.ATTENDANCE);
		assertThat(saved.getIncidentSeverity()).isEqualTo(IncidentSeverity.MEDIUM);
		assertThat(saved.getCreatedBy()).isEqualTo(HistoryEntryFixture.AUTHOR);
		assertThat(saved.getCreatedAt()).isNotNull();
	}

	/** Every entry of the collaborator and none of the other one, newest first; on the same day, last logged first. */
	@Test
	void findsTheWholeHistoryNewestFirst() {
		List<HistoryEntry> history = repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId);
		List<Long> ids = history.stream().map(HistoryEntry::getId).toList();

		assertThat(history).hasSize(9).allMatch(entry -> entry.getEmployeeId() == employeeId);
		assertThat(history.getFirst().getEventDate()).isEqualTo(LAST);
		assertThat(history.getLast().getEventDate()).isEqualTo(FIRST);
		assertThat(ids.indexOf(sameDaySecond.getId())).isEqualTo(ids.indexOf(sameDayFirst.getId()) - 1);
	}

	/** The type filter keeps only that type, of this collaborator, in timeline order. */
	@Test
	void filtersByType() {
		List<HistoryEntry> evaluations = repository
			.findAll(ofEmployee(employeeId).and(ofType(HistoryEntryType.EVALUATION)), TIMELINE);

		assertThat(evaluations).extracting(HistoryEntry::getEventDate)
			.containsExactly(LAST, LocalDate.of(2025, 11, 14), LocalDate.of(2025, 1, 28));
	}

	/** The range includes both ends. */
	@Test
	void filtersByRangeIncludingBothEnds() {
		assertThat(repository.findAll(ofEmployee(employeeId).and(between(FIRST, FIRST)), TIMELINE)).hasSize(1);
		assertThat(repository.findAll(ofEmployee(employeeId).and(between(START_2026, END_2026)), TIMELINE))
			.hasSize(5);
	}

	/** Type and range together: only the entries that match both. */
	@Test
	void combinesTypeAndRange() {
		Specification<HistoryEntry> filters = Specification.allOf(ofEmployee(employeeId),
				ofType(HistoryEntryType.RECOGNITION), between(START_2026, END_2026));

		assertThat(repository.findAll(filters, TIMELINE)).extracting(HistoryEntry::getEventDate)
			.containsExactly(LocalDate.of(2026, 6, 20), LocalDate.of(2026, 2, 10));
	}

	/** The counts follow the range, and a type without entries in it is absent. */
	@Test
	void countsEachTypeWithinTheRange() {
		assertThat(repository.countByType(employeeId, FIRST, LAST)).containsExactlyInAnyOrder(
				new TypeCount(HistoryEntryType.EVALUATION, 3), new TypeCount(HistoryEntryType.RECOGNITION, 3),
				new TypeCount(HistoryEntryType.INCIDENT, 1), new TypeCount(HistoryEntryType.ROLE_CHANGE, 2));
		assertThat(repository.countByType(employeeId, START_2026, LocalDate.of(2026, 2, 28)))
			.containsExactlyInAnyOrder(new TypeCount(HistoryEntryType.RECOGNITION, 1),
					new TypeCount(HistoryEntryType.INCIDENT, 1));
	}

	private long insertEmployee(String code, long positionId) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'M'), :position, DATE '2024-11-04',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'))
				RETURNING id""")
			.param("code", code)
			.param("position", positionId)
			.query(Long.class)
			.single();
	}

}
