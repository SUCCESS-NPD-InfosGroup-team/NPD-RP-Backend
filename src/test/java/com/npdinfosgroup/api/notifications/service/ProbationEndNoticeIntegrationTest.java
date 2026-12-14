package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.persistence.entity.Notice;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeStatus;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The probation end notice run by the real notice job against the database
 * ({@code docs/specs/SCRUM-243/design.md}): three notices for one day 90, each once; no more after the
 * probation evaluation is logged, after Baja or after unchecking probation; a new day 90 after
 * correcting the contract start date; and the form attached (spec CA-01, CA-03, CA-05, CA-07, CA-10,
 * CA-12, CA-13). The e-mails go to the log sender.
 * <p>
 * The dates are far in the future, so the people of other tests never get a notice here.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProbationEndNoticeIntegrationTest {

	/** Day 90 of Ana's probation. */
	private static final LocalDate END = LocalDate.of(2041, 6, 30);

	@Autowired
	private NoticeRunService runs;

	@Autowired
	private NoticeRepository notices;

	@Autowired
	private JdbcClient jdbc;

	private long anaId;

	/** Ana, on probation in "PN Portal", led by Lorena, with day 90 on {@link #END}. */
	@BeforeEach
	void createPeople() {
		NoticeTestUsers.createAll(jdbc);
		long client = jdbc.sql("INSERT INTO client (name) VALUES ('PN BANESCO') RETURNING id").query(Long.class).single();
		long project = jdbc.sql("INSERT INTO project (client_id, name, active) VALUES (:client, 'PN Portal', true) RETURNING id")
			.param("client", client)
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO job_position (name) VALUES ('PN Posicion')").update();
		long lorena = insertEmployee("PN-0", "PN Lorena", null, null, END.minusYears(5), false);
		anaId = insertEmployee("PN-1", "PN Ana", project, lorena, END.minusDays(90), true);
	}

	/** Deletes the notices and rows of the test; the history goes with the employees. */
	@AfterEach
	void cleanUp() {
		NoticeTestUsers.deleteAll(jdbc);
		jdbc.sql("DELETE FROM notice WHERE subject_key = :key").param("key", "employee:" + anaId).update();
		jdbc.sql("UPDATE employee SET leader_id = NULL WHERE code LIKE 'PN-%'").update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'PN-%'").update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'PN %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'PN %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'PN %'").update();
	}

	/** 16 days before nothing; then 15, 8 and 1 days before, each once even if run again; nothing after. */
	@Test
	void sendsTheThreeNoticesOfADay90Once() {
		runs.runNow(END.minusDays(16));
		assertThat(noticesOfAna()).isEmpty();

		runs.runNow(END.minusDays(15));
		runs.runNow(END.minusDays(15));
		runs.runNow(END.minusDays(9));
		runs.runNow(END.minusDays(8));
		runs.runNow(END.minusDays(2));
		runs.runNow(END.minusDays(1));
		runs.runNow(END);
		runs.runNow(END.plusDays(1));

		assertThat(noticesOfAna()).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(END, 2), tuple(END, 3));
	}

	/** Sent to the ACTIVE Operations users only (SCRUM-313), with the form attached, and delivered. */
	@Test
	void sendsItToOperationsWithTheForm() {
		runs.runNow(END.minusDays(15));

		assertThat(noticesOfAna()).singleElement().satisfies(notice -> {
			assertThat(List.of(notice.getRecipients().split(","))).contains(NoticeTestUsers.OPERATIONS)
				.doesNotContain(NoticeTestUsers.CUSTOMER_SUCCESS);
			assertThat(notice.getCc()).isNull();
			assertThat(notice.getAttachments()).isEqualTo("formato-evaluacion-periodo-prueba.pdf");
			assertThat(notice.getSubject()).isEqualTo("Fin de periodo de prueba: PN Ana (15 días)");
			assertThat(notice.getStatus()).isEqualTo(NoticeStatus.SENT);
		});
	}

	/** Spec CA-03: once the probation evaluation is logged, no more notices. */
	@Test
	void stopsOnceTheEvaluationIsLogged() {
		runs.runNow(END.minusDays(15));
		jdbc.sql("""
				INSERT INTO history_entry (employee_id, type, event_date, evaluation_kind, talent_review_id, rating,
				                           created_by)
				VALUES (:id, 'EVALUATION', :date, 'PROBATION', 1, 4, 'test')""")
			.param("id", anaId)
			.param("date", END.minusDays(10), Types.DATE)
			.update();

		runs.runNow(END.minusDays(8));
		runs.runNow(END.minusDays(1));

		assertThat(noticesOfAna()).extracting(Notice::getStep).containsExactly(1);
	}

	/** Spec CA-05: once on Baja, no more notices. */
	@Test
	void stopsOnBaja() {
		runs.runNow(END.minusDays(15));
		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = 'BAJA') WHERE id = :id")
			.param("id", anaId)
			.update();

		runs.runNow(END.minusDays(8));

		assertThat(noticesOfAna()).extracting(Notice::getStep).containsExactly(1);
	}

	/** Spec CA-13: with «En periodo de prueba» unchecked, no more notices. */
	@Test
	void stopsWhenProbationIsUnchecked() {
		runs.runNow(END.minusDays(15));
		jdbc.sql("UPDATE employee SET on_probation = false WHERE id = :id").param("id", anaId).update();

		runs.runNow(END.minusDays(8));

		assertThat(noticesOfAna()).extracting(Notice::getStep).containsExactly(1);
	}

	/** Spec CA-12: a corrected contract start date moves day 90; the old date is silent, the new one starts at 1. */
	@Test
	void startsAgainWhenDay90Moves() {
		runs.runNow(END.minusDays(15));
		LocalDate newEnd = END.plusDays(30);
		jdbc.sql("UPDATE employee SET hire_date = :hire WHERE id = :id")
			.param("hire", newEnd.minusDays(90), Types.DATE)
			.param("id", anaId)
			.update();

		runs.runNow(END.minusDays(8));
		runs.runNow(newEnd.minusDays(15));

		assertThat(noticesOfAna()).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(newEnd, 1));
	}

	private List<Notice> noticesOfAna() {
		return notices.findAll()
			.stream()
			.filter(notice -> notice.getType() == NoticeType.PROBATION_END
					&& notice.getSubjectKey().equals("employee:" + anaId))
			.sorted(Comparator.comparing(Notice::getDueDate).thenComparing(Notice::getStep))
			.toList();
	}

	private long insertEmployee(String code, String name, Long project, Long leader, LocalDate hireDate,
			boolean onProbation) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, project_id,
				                      leader_id, on_probation)
				VALUES (:code, :name,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'PN Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'),
				        :project, :leader, :onProbation)
				RETURNING id""")
			.param("code", code)
			.param("name", name)
			.param("project", project, Types.BIGINT)
			.param("leader", leader, Types.BIGINT)
			.param("hireDate", hireDate, Types.DATE)
			.param("onProbation", onProbation)
			.query(Long.class)
			.single();
	}

}
