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
 * The assignment end reminder run by the real notice job against the database
 * ({@code docs/specs/SCRUM-244/design.md}): three reminders for one client and date, each once, with both
 * people in one e-mail; a moved end date starting again; Baja and a move to another client; and the
 * contract end notice to Customer Success as a separate notice (spec CA-01, CA-04, CA-07, CA-10, CA-12, CA-13). The
 * e-mails go to the log sender.
 * <p>
 * The dates are far in the future, so the people of other tests never get a reminder here.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AssignmentEndNoticeIntegrationTest {

	/** End date of Ana's and Beto's assignments at Banesco. */
	private static final LocalDate END = LocalDate.of(2041, 6, 30);

	@Autowired
	private NoticeRunService runs;

	@Autowired
	private NoticeRepository notices;

	@Autowired
	private JdbcClient jdbc;

	private long banescoId;

	private long tigoId;

	private long portalId;

	private long soporteId;

	private long anaId;

	private long betoId;

	/** Ana and Beto in "AN Portal" of "AN BANESCO", both ending on {@link #END}; "AN Soporte" of "AN TIGO". */
	@BeforeEach
	void createAssignments() {
		NoticeTestUsers.createAll(jdbc);
		banescoId = insertClient("AN BANESCO");
		tigoId = insertClient("AN TIGO");
		portalId = insertProject(banescoId, "AN Portal", null);
		soporteId = insertProject(tigoId, "AN Soporte", null);
		jdbc.sql("INSERT INTO job_position (name) VALUES ('AN Posicion')").update();
		anaId = insertEmployee("AN-1", "AN Ana", portalId, END);
		betoId = insertEmployee("AN-2", "AN Beto", portalId, END);
	}

	/** Deletes the notices and rows of the test. */
	@AfterEach
	void cleanUp() {
		NoticeTestUsers.deleteAll(jdbc);
		jdbc.sql("DELETE FROM notice WHERE subject_key IN (:keys)")
			.param("keys", List.of("client:" + banescoId, "client:" + tigoId, "project:" + portalId,
					"project:" + soporteId))
			.update();
		jdbc.sql("DELETE FROM employee WHERE code LIKE 'AN-%'").update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'AN %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'AN %'").update();
		jdbc.sql("DELETE FROM job_position WHERE name LIKE 'AN %'").update();
	}

	/** 31 days before nothing; then 30, 15 and 7 days before, each once even if run again; nothing after. */
	@Test
	void sendsTheThreeRemindersOfAClientAndDateOnce() {
		runs.runNow(END.minusDays(31));
		assertThat(remindersOf(banescoId)).isEmpty();

		runs.runNow(END.minusDays(30));
		runs.runNow(END.minusDays(30));
		runs.runNow(END.minusDays(16));
		runs.runNow(END.minusDays(15));
		runs.runNow(END.minusDays(8));
		runs.runNow(END.minusDays(7));
		runs.runNow(END);
		runs.runNow(END.plusDays(1));

		assertThat(remindersOf(banescoId)).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(END, 2), tuple(END, 3));
	}

	/** Spec CA-06, CA-10: one e-mail to the ACTIVE Customer Success users for both people (SCRUM-313). */
	@Test
	void sendsOneEmailPerClientAndDate() {
		runs.runNow(END.minusDays(30));

		assertThat(remindersOf(banescoId)).singleElement().satisfies(notice -> {
			assertThat(List.of(notice.getRecipients().split(","))).contains(NoticeTestUsers.CUSTOMER_SUCCESS)
				.doesNotContain(NoticeTestUsers.PENDING_CUSTOMER_SUCCESS);
			assertThat(notice.getCc()).isNull();
			assertThat(notice.getSubject()).isEqualTo("Asignaciones por terminar: AN BANESCO · 30/06/2041 (30 días)");
			assertThat(notice.getTextBody()).contains("AN Ana").contains("AN Beto");
			assertThat(notice.getStatus()).isEqualTo(NoticeStatus.SENT);
		});
	}

	/** Spec CA-04: a moved end date starts again at the first reminder; the old date stays silent. */
	@Test
	void startsAgainWhenTheEndDateMoves() {
		runs.runNow(END.minusDays(30));
		LocalDate newEnd = END.plusDays(60);
		jdbc.sql("UPDATE employee SET project_end_date = :end WHERE code LIKE 'AN-%'")
			.param("end", newEnd, Types.DATE)
			.update();

		runs.runNow(END.minusDays(15));
		runs.runNow(newEnd.minusDays(30));

		assertThat(remindersOf(banescoId)).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(newEnd, 1));
	}

	/**
	 * Spec CA-13: Ana on Baja and Beto moved to Tigo before the reminder: nothing for Banesco, and Beto's
	 * reminder follows his new client.
	 */
	@Test
	void followsBajaAndMoves() {
		jdbc.sql("UPDATE employee SET status_id = (SELECT id FROM resource_status WHERE code = 'BAJA') WHERE id = :id")
			.param("id", anaId)
			.update();
		jdbc.sql("UPDATE employee SET project_id = :project WHERE id = :id")
			.param("project", soporteId)
			.param("id", betoId)
			.update();

		runs.runNow(END.minusDays(30));

		assertThat(remindersOf(banescoId)).isEmpty();
		assertThat(remindersOf(tigoId)).singleElement().satisfies(notice -> {
			assertThat(notice.getTextBody()).contains("AN Beto").doesNotContain("AN Ana");
		});
	}

	/** Spec CA-07: the project's contract end on the same day is another notice, to Sales. */
	@Test
	void keepsTheContractEndAsAnotherNotice() {
		jdbc.sql("UPDATE project SET contract_end_date = :end WHERE id = :id")
			.param("end", END, Types.DATE)
			.param("id", portalId)
			.update();

		runs.runNow(END.minusDays(30));

		assertThat(remindersOf(banescoId)).hasSize(1);
		assertThat(notices.findAll()).filteredOn(notice -> notice.getType() == NoticeType.CLIENT_CONTRACT_END
				&& notice.getSubjectKey().equals("project:" + portalId))
			.singleElement()
			.extracting(Notice::getDueDate)
			.isEqualTo(END);
	}

	private List<Notice> remindersOf(long clientId) {
		return notices.findAll()
			.stream()
			.filter(notice -> notice.getType() == NoticeType.ASSIGNMENT_END
					&& notice.getSubjectKey().equals("client:" + clientId))
			.sorted(Comparator.comparing(Notice::getDueDate).thenComparing(Notice::getStep))
			.toList();
	}

	private long insertClient(String name) {
		return jdbc.sql("INSERT INTO client (name) VALUES (:name) RETURNING id")
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private long insertProject(long clientId, String name, LocalDate contractEnd) {
		return jdbc.sql("""
				INSERT INTO project (client_id, name, contract_end_date, active)
				VALUES (:client, :name, :contractEnd, true) RETURNING id""")
			.param("client", clientId)
			.param("name", name)
			.param("contractEnd", contractEnd, Types.DATE)
			.query(Long.class)
			.single();
	}

	private long insertEmployee(String code, String name, long projectId, LocalDate projectEnd) {
		return jdbc.sql("""
				INSERT INTO employee (code, full_name, gender_id, job_position_id, hire_date, status_id, project_id,
				                      project_end_date)
				VALUES (:code, :name,
				        (SELECT id FROM gender WHERE code = 'F'),
				        (SELECT id FROM job_position WHERE name = 'AN Posicion'),
				        :hireDate,
				        (SELECT id FROM resource_status WHERE code = 'ACTIVO'),
				        :project, :projectEnd)
				RETURNING id""")
			.param("code", code)
			.param("name", name)
			.param("project", projectId)
			.param("projectEnd", projectEnd, Types.DATE)
			.param("hireDate", END.minusYears(2), Types.DATE)
			.query(Long.class)
			.single();
	}

}
