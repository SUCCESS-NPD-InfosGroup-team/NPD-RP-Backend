package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Types;
import java.time.LocalDate;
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
 * The client contract end notice run by the real notice job against the database
 * ({@code docs/specs/SCRUM-194/design.md}): the 30- and 15-day notices of one end date, no duplicates, a
 * moved date starting again, nothing after the end, and nothing for a project without end date (spec
 * CA-01, CA-02, CA-03, CA-05, CA-07, CA-09), sent to the ACTIVE users of each role (SCRUM-313). The
 * e-mails go to the log sender.
 * <p>
 * The dates are far in the future, so the projects of other tests never get a notice here.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ClientContractEndNoticeIntegrationTest {

	private static final LocalDate END = LocalDate.of(2041, 6, 30);

	@Autowired
	private NoticeRunService runs;

	@Autowired
	private NoticeRepository notices;

	@Autowired
	private JdbcClient jdbc;

	private long portalId;

	private long sinFechaId;

	/** Client "CN BANESCO" with "CN Portal" (contract ends on {@link #END}) and "CN Sin fecha" (no end). */
	@BeforeEach
	void createProjects() {
		NoticeTestUsers.createAll(jdbc);
		long client = jdbc.sql("INSERT INTO client (name) VALUES ('CN BANESCO') RETURNING id").query(Long.class).single();
		portalId = insertProject(client, "CN Portal", END);
		sinFechaId = insertProject(client, "CN Sin fecha", null);
	}

	/** Deletes the notices and rows of the test. */
	@AfterEach
	void cleanUp() {
		NoticeTestUsers.deleteAll(jdbc);
		jdbc.sql("DELETE FROM notice WHERE subject_key IN (:keys)")
			.param("keys", List.of("project:" + portalId, "project:" + sinFechaId))
			.update();
		jdbc.sql("DELETE FROM project WHERE client_id IN (SELECT id FROM client WHERE name LIKE 'CN %')").update();
		jdbc.sql("DELETE FROM client WHERE name LIKE 'CN %'").update();
	}

	/** 31 days before nothing; 30 days before step 1, once even if run again; 15 days before step 2. */
	@Test
	void sendsTheTwoNoticesOfAnEndDateOnce() {
		runs.runNow(END.minusDays(31));
		assertThat(noticesOf(portalId)).isEmpty();

		runs.runNow(END.minusDays(30));
		runs.runNow(END.minusDays(30));
		runs.runNow(END.minusDays(20));
		assertThat(noticesOf(portalId)).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1));

		runs.runNow(END.minusDays(15));
		runs.runNow(END.minusDays(1));
		runs.runNow(END);
		runs.runNow(END.plusDays(1));
		assertThat(noticesOf(portalId)).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(END, 2));
	}

	/** Recorded to the ACTIVE Customer Success users, the Operations users in copy, and sent (SCRUM-313). */
	@Test
	void recordsTheRecipientsAndSendsIt() {
		runs.runNow(END.minusDays(30));

		assertThat(noticesOf(portalId)).singleElement().satisfies(notice -> {
			assertThat(notice.getType()).isEqualTo(NoticeType.CLIENT_CONTRACT_END);
			assertThat(List.of(notice.getRecipients().split(","))).contains(NoticeTestUsers.CUSTOMER_SUCCESS)
				.doesNotContain(NoticeTestUsers.PENDING_CUSTOMER_SUCCESS, NoticeTestUsers.OPERATIONS);
			assertThat(List.of(notice.getCc().split(","))).contains(NoticeTestUsers.OPERATIONS);
			assertThat(notice.getSubject()).isEqualTo("Fin de contrato próximo: CN BANESCO · CN Portal (30 días)");
			assertThat(notice.getStatus()).isEqualTo(NoticeStatus.SENT);
		});
	}

	/**
	 * SCRUM-59 CA-03: a user excluded from the notice is left out of it; the exclusion goes away with the user
	 * (cascade), when the test deletes them.
	 */
	@Test
	void leavesOutTheExcludedUsers() {
		jdbc.sql("""
				INSERT INTO notice_exclusion (notice_setting_id, app_user_id, excluded_by, excluded_at)
				SELECT s.id, u.id, 'test', now() FROM notice_setting s, app_user u
				WHERE s.type = 'CLIENT_CONTRACT_END' AND u.email = :email""")
			.param("email", NoticeTestUsers.OPERATIONS)
			.update();

		runs.runNow(END.minusDays(30));

		assertThat(noticesOf(portalId)).singleElement().satisfies(notice -> {
			assertThat(List.of(notice.getRecipients().split(","))).contains(NoticeTestUsers.CUSTOMER_SUCCESS);
			assertThat(notice.getCc() == null ? List.of() : List.of(notice.getCc().split(",")))
				.doesNotContain(NoticeTestUsers.OPERATIONS);
		});
	}

	/** Spec CA-03: after the date moves, the old date stays silent and the new one starts at step 1. */
	@Test
	void startsAgainWhenTheEndDateMoves() {
		runs.runNow(END.minusDays(30));
		LocalDate newEnd = END.plusDays(60);
		jdbc.sql("UPDATE project SET contract_end_date = :end WHERE id = :id")
			.param("end", newEnd, Types.DATE)
			.param("id", portalId)
			.update();

		runs.runNow(END.minusDays(15));
		assertThat(noticesOf(portalId)).hasSize(1);

		runs.runNow(newEnd.minusDays(30));
		assertThat(noticesOf(portalId)).extracting(Notice::getDueDate, Notice::getStep)
			.containsExactly(tuple(END, 1), tuple(newEnd, 1));
	}

	/** Spec CA-05: a project without contract end never gets a notice. */
	@Test
	void ignoresAProjectWithoutEndDate() {
		runs.runNow(END.minusDays(30));

		assertThat(noticesOf(sinFechaId)).isEmpty();
	}

	private List<Notice> noticesOf(long projectId) {
		return notices.findAll()
			.stream()
			.filter(notice -> notice.getType() == NoticeType.CLIENT_CONTRACT_END
					&& notice.getSubjectKey().equals("project:" + projectId))
			.sorted((a, b) -> a.getDueDate().equals(b.getDueDate()) ? Integer.compare(a.getStep(), b.getStep())
					: a.getDueDate().compareTo(b.getDueDate()))
			.toList();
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

}
