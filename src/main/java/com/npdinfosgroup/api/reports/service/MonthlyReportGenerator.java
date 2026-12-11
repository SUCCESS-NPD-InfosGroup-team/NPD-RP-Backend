package com.npdinfosgroup.api.reports.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMember;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportStatus;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMemberRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes one monthly report ({@code docs/specs/SCRUM-265/design.md}, Decisions 1 to 3): the collaborators
 * with a project now, the hires against the previous report and the departures of the month
 * ({@link MonthlyDepartureFinder}), all in one transaction; or, when that fails, the failure.
 */
@Service
public class MonthlyReportGenerator {

	/** Longest failure text kept; the column is unbounded, but a stack of causes is not needed. */
	private static final int FAILURE_LENGTH = 2000;

	private final MonthlyReportRepository reports;

	private final MonthlyReportMemberRepository members;

	private final MonthlyReportMovementRepository movements;

	private final ResourceQueryService resources;

	private final MonthlyDepartureFinder departures;

	private final Clock clock;

	/**
	 * Creates the generator.
	 *
	 * @param reports the reports
	 * @param members the collaborators of each report
	 * @param movements the hires and departures of each report
	 * @param resources the collaborators with a project
	 * @param departures the departures of a month
	 * @param clock the application clock, for the times of the attempt
	 */
	MonthlyReportGenerator(MonthlyReportRepository reports, MonthlyReportMemberRepository members,
			MonthlyReportMovementRepository movements, ResourceQueryService resources, MonthlyDepartureFinder departures,
			Clock clock) {
		this.reports = reports;
		this.members = members;
		this.movements = movements;
		this.resources = resources;
		this.departures = departures;
		this.clock = clock;
	}

	/**
	 * Generates the report of a month from the data as it is now, replacing an earlier attempt (a failed
	 * one, or one generated before the month closed). Two runs of the same month at once: one of them fails
	 * on the unique period or on the version of the row and rolls back (HU-01 CA-02).
	 *
	 * @param month the month
	 * @throws org.springframework.dao.DataIntegrityViolationException if another run saved the month first
	 * @throws org.springframework.orm.ObjectOptimisticLockingFailureException if another run changed its row
	 */
	@Transactional
	public void generate(YearMonth month) {
		LocalDate period = month.atDay(1);
		reports.findByPeriod(period).ifPresent(earlier -> {
			members.deleteByReportId(earlier.getId());
			movements.deleteByReportId(earlier.getId());
		});
		MonthlyReport report = reports.findByPeriod(period).orElseGet(() -> newReport(period));
		Optional<MonthlyReport> previous = reports.findFirstByPeriodLessThanAndStatusOrderByPeriodDesc(period,
				MonthlyReportStatus.GENERATED);
		List<RosterPerson> roster = resources.monthlyRoster();
		List<MonthlyReportMovement> hires = previous.map(earlier -> hires(roster, earlier, month)).orElse(List.of());
		List<MonthlyReportMovement> exits = departures.find(month);

		Instant now = Instant.now(clock);
		report.setStatus(MonthlyReportStatus.GENERATED);
		report.setGeneratedAt(now);
		report.setFirstReport(previous.isEmpty());
		report.setTotal(roster.size());
		report.setHireCount(hires.size());
		report.setDepartureCount(exits.size());
		report.setAttempts(report.getAttempts() + 1);
		report.setLastAttemptAt(now);
		report.setFailureReason(null);
		Long reportId = reports.saveAndFlush(report).getId();

		members.saveAll(roster.stream().map(person -> member(reportId, person)).toList());
		List<MonthlyReportMovement> rows = new ArrayList<>(hires);
		rows.addAll(exits);
		rows.forEach(row -> row.setReportId(reportId));
		movements.saveAll(rows);
	}

	/**
	 * Records that a month could not be generated, so the screen shows it and the next tick retries it
	 * (HU-01 CA-04). A report already generated (before the month closed) keeps its figures; only the
	 * attempt is counted.
	 *
	 * @param month the month
	 * @param failure what went wrong; kept for the logs and the database, never returned by the API
	 */
	@Transactional
	public void recordFailure(YearMonth month, RuntimeException failure) {
		LocalDate period = month.atDay(1);
		MonthlyReport report = reports.findByPeriod(period).orElseGet(() -> newReport(period));
		if (report.getStatus() != MonthlyReportStatus.GENERATED) {
			report.setStatus(MonthlyReportStatus.FAILED);
		}
		report.setAttempts(report.getAttempts() + 1);
		report.setLastAttemptAt(Instant.now(clock));
		String text = failure.getClass().getName() + ": " + failure.getMessage();
		report.setFailureReason(text.substring(0, Math.min(text.length(), FAILURE_LENGTH)));
		reports.save(report);
	}

	/** The people of the list who were not in the previous report (spec, «Alta»). */
	private List<MonthlyReportMovement> hires(List<RosterPerson> roster, MonthlyReport previous, YearMonth month) {
		Set<Long> before = Set.copyOf(members.findEmployeeIds(previous.getId()));
		return roster.stream().filter(person -> !before.contains(person.id())).map(person -> hire(person, month)).toList();
	}

	/**
	 * A hire is dated on the start of the assignment that put the person in the list, if it falls in the
	 * month; otherwise on the first day of the month (spec Q-01).
	 */
	private static MonthlyReportMovement hire(RosterPerson person, YearMonth month) {
		LocalDate start = person.assignmentStart();
		MonthlyReportMovement row = new MonthlyReportMovement();
		row.setType(MovementType.HIRE);
		row.setReason(MovementReason.NEW_IN_REPORT);
		row.setMovementDate(start != null && YearMonth.from(start).equals(month) ? start : month.atDay(1));
		row.setEmployeeId(person.id());
		row.setEmployeeNumber(person.employeeNumber());
		row.setFullName(person.name());
		row.setClientName(person.client());
		row.setProjectName(person.project());
		row.setNpdLeadName(person.npdLeadName());
		return row;
	}

	private static MonthlyReportMember member(Long reportId, RosterPerson person) {
		MonthlyReportMember member = new MonthlyReportMember();
		member.setReportId(reportId);
		member.setEmployeeId(person.id());
		member.setEmployeeNumber(person.employeeNumber());
		member.setFullName(person.name());
		member.setClientName(person.client());
		member.setProjectName(person.project());
		member.setNpdLeadName(person.npdLeadName());
		return member;
	}

	private static MonthlyReport newReport(LocalDate period) {
		MonthlyReport report = new MonthlyReport();
		report.setPeriod(period);
		return report;
	}

}
