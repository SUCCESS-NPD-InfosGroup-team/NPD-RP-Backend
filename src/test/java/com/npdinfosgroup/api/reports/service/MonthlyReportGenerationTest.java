package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMemberRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Two monthly reports in a row against the database (SCRUM-265): the second one finds as a hire the person
 * added after the first, and each report keeps its own list.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MonthlyReportGenerationTest {

	private static final YearMonth JANUARY = YearMonth.of(2031, 1);

	private static final YearMonth FEBRUARY = YearMonth.of(2031, 2);

	@Autowired
	private MonthlyReportGenerator generator;

	@Autowired
	private MonthlyReportRepository reports;

	@Autowired
	private MonthlyReportMemberRepository members;

	@Autowired
	private MonthlyReportMovementRepository movements;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the rows of the test. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM monthly_report WHERE period >= DATE '2031-01-01'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'MG-%'").update();
		jdbc.sql("DELETE FROM project WHERE name LIKE 'MG %'").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'MG %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'MG %'").update();
	}

	/** January counts one person; February adds a second one, its hire, and both lists stay as they were. */
	@Test
	void comparesEachReportWithThePreviousOne() {
		long position = insert("INSERT INTO job_position (name) VALUES ('MG Analista') RETURNING id");
		long client = insert("INSERT INTO client (name) VALUES ('MG ACME') RETURNING id");
		long project = insert("INSERT INTO project (client_id, name) VALUES (" + client + ", 'MG Portal') RETURNING id");
		long first = insertEmployee("MG-1", position, project);

		generator.generate(JANUARY);
		long second = insertEmployee("MG-2", position, project);
		generator.generate(FEBRUARY);

		MonthlyReport january = reports.findByPeriod(JANUARY.atDay(1)).orElseThrow();
		MonthlyReport february = reports.findByPeriod(FEBRUARY.atDay(1)).orElseThrow();
		assertThat(february.getStatus()).isEqualTo(MonthlyReportStatus.GENERATED);
		assertThat(february.isFirstReport()).isFalse();
		assertThat(february.getTotal()).isEqualTo(january.getTotal() + 1);
		assertThat(members.findEmployeeIds(january.getId())).contains(first).doesNotContain(second);
		assertThat(members.findEmployeeIds(february.getId())).contains(first, second);
		List<MonthlyReportMovement> hires = movements.findByReportId(february.getId(), Pageable.unpaged()).getContent();
		assertThat(hires).singleElement().satisfies(hire -> {
			assertThat(hire.getEmployeeId()).isEqualTo(second);
			assertThat(hire.getEmployeeNumber()).isEqualTo("MG-2");
			assertThat(hire.getClientName()).isEqualTo("MG ACME");
			assertThat(hire.getProjectName()).isEqualTo("MG Portal");
			assertThat(hire.getMovementDate()).isEqualTo(LocalDate.of(2031, 2, 1));
		});

		generator.generate(FEBRUARY);
		assertThat(movements.findByReportId(february.getId(), Pageable.unpaged()).getTotalElements()).isEqualTo(1);
		assertThat(reports.findByPeriod(FEBRUARY.atDay(1)).orElseThrow().getAttempts()).isEqualTo(2);
	}

	private long insert(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

	private long insertEmployee(String code, long position, long project) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, level, hire_date, status_id, project_id)
				VALUES (:code, :code, (SELECT id FROM gender WHERE code = 'F'), :position, 3, DATE '2025-01-06',
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'), :project)
				RETURNING id""")
			.param("code", code)
			.param("position", position)
			.param("project", project)
			.query(Long.class)
			.single();
	}

}
