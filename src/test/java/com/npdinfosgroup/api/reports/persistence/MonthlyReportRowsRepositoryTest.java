package com.npdinfosgroup.api.reports.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMember;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMemberRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The rows of a monthly report (SCRUM-265): the entities match the migration, the list gives who was counted,
 * the movements page in date and name order, and the rows go with their report.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MonthlyReportRowsRepositoryTest {

	@Autowired
	private MonthlyReportRepository reports;

	@Autowired
	private MonthlyReportMemberRepository members;

	@Autowired
	private MonthlyReportMovementRepository movements;

	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	private JdbcClient jdbc;

	/** Deletes the reports of the test, with their rows. */
	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM monthly_report WHERE period >= DATE '2031-01-01'").update();
	}

	/**
	 * The movements page by date, then name; the list gives the ids of who was counted; deleting the rows of
	 * a report leaves the report, and deleting the report takes its rows.
	 */
	@Test
	void keepsTheRowsOfAReport() {
		MonthlyReport report = report();
		members.save(member(report.getId(), 10L));
		members.save(member(report.getId(), 11L));
		movements.save(movement(report.getId(), LocalDate.of(2031, 8, 20), "Bruno"));
		movements.save(movement(report.getId(), LocalDate.of(2031, 8, 5), "Zoe"));
		movements.save(movement(report.getId(), LocalDate.of(2031, 8, 20), "Ana"));

		Page<MonthlyReportMovement> page = movements.findByReportId(report.getId(),
				PageRequest.of(0, 2, Sort.by("movementDate", "fullName", "id")));

		assertThat(page.getTotalElements()).isEqualTo(3);
		assertThat(page.getContent()).extracting(MonthlyReportMovement::getFullName).containsExactly("Zoe", "Ana");
		assertThat(members.findEmployeeIds(report.getId())).containsExactlyInAnyOrder(10L, 11L);

		transactions.executeWithoutResult(status -> {
			assertThat(members.deleteByReportId(report.getId())).isEqualTo(2);
			assertThat(movements.deleteByReportId(report.getId())).isEqualTo(3);
		});
		assertThat(reports.findById(report.getId())).isPresent();

		members.save(member(report.getId(), 12L));
		reports.deleteById(report.getId());
		assertThat(members.findEmployeeIds(report.getId())).isEmpty();
	}

	private MonthlyReport report() {
		MonthlyReport report = new MonthlyReport();
		report.setPeriod(LocalDate.of(2031, 8, 1));
		report.setStatus(MonthlyReportStatus.GENERATED);
		report.setGeneratedAt(Instant.parse("2031-09-01T11:00:00Z"));
		report.setTotal(40);
		report.setHireCount(2);
		report.setDepartureCount(1);
		report.setLastAttemptAt(Instant.parse("2031-09-01T11:00:00Z"));
		return reports.save(report);
	}

	private static MonthlyReportMember member(Long reportId, Long employeeId) {
		MonthlyReportMember member = new MonthlyReportMember();
		member.setReportId(reportId);
		member.setEmployeeId(employeeId);
		member.setEmployeeNumber("MR-" + employeeId);
		member.setFullName("Persona " + employeeId);
		return member;
	}

	private static MonthlyReportMovement movement(Long reportId, LocalDate date, String name) {
		MonthlyReportMovement movement = new MonthlyReportMovement();
		movement.setReportId(reportId);
		movement.setType(MovementType.HIRE);
		movement.setReason(MovementReason.NEW_IN_REPORT);
		movement.setMovementDate(date);
		movement.setEmployeeId(1L);
		movement.setEmployeeNumber("MR-1");
		movement.setFullName(name);
		return movement;
	}

}
