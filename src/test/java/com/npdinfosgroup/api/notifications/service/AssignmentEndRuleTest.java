package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.AssignmentEndingResource;
import com.npdinfosgroup.api.planner.service.ResourceSearchService;
import com.npdinfosgroup.api.shared.security.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The assignment end reminder of HE-04-HU-03 ({@code docs/specs/SCRUM-244/design.md}), with the planner
 * mocked and the real texts of {@code messages.properties}: the step for the days left, the grouping by
 * client and date, the recipients by role with the users mocked (SCRUM-313) and the content of the e-mail.
 */
class AssignmentEndRuleTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

	private static final List<String> CUSTOMER_SUCCESS = List.of("cs@infosgroup.com");

	private static final List<String> OPERATIONS = List.of("operaciones.npd@infosgroup.com");

	private final ResourceSearchService resources = mock(ResourceSearchService.class);

	private final NoticeRecipients recipients = mock(NoticeRecipients.class);

	private final NoticeSettingsService settings = mock(NoticeSettingsService.class);

	/** One step per reminder reached: 1 from 30 to 16 days left, 2 from 15 to 8, 3 from 7 to the end date. */
	@ParameterizedTest
	@CsvSource({ "30, 1", "16, 1", "15, 2", "8, 2", "7, 3", "0, 3" })
	void givesTheStepForTheDaysLeft(long daysLeft, int step) {
		assertThat(rule(CUSTOMER_SUCCESS, "").stepFor(daysLeft)).isEqualTo(step);
	}

	/**
	 * Spec CA-10: one reminder per client and date, with its people by project and name; another date of
	 * the same client and another client are other reminders.
	 */
	@Test
	void groupsByClientAndDate() {
		// In the order of the query: by end date, then client
		due(assignment(1, "Carla", 7, "Portal", 20), assignment(2, "Ana", 7, "Portal", 20),
				assignment(3, "Beto", 7, "App", 20), assignment(5, "Elena", 8, "Soporte", 20),
				assignment(4, "Dario", 7, "Portal", 25));

		List<NoticeCandidate> notices = rule(CUSTOMER_SUCCESS, "").dueOn(TODAY);

		assertThat(notices).extracting(NoticeCandidate::subjectKey, NoticeCandidate::dueDate, NoticeCandidate::step)
			.containsExactly(tuple("client:7", TODAY.plusDays(20), 1), tuple("client:8", TODAY.plusDays(20), 1),
					tuple("client:7", TODAY.plusDays(25), 1));
		assertThat(notices.getFirst().content().rows()).extracting(row -> row.getFirst())
			.containsExactly("Beto", "Ana", "Carla");
	}

	/** Spec CA-01, CA-03, CA-06, CA-09: to Customer Success, no copy, with the details of each person. */
	@Test
	void sendsToCustomerSuccessWithTheDetails() {
		due(assignment(1, "Ana Torres", 7, "Portal", 30));

		NoticeCandidate notice = rule(CUSTOMER_SUCCESS, "https://npd.example.com").dueOn(TODAY).getFirst();

		assertThat(notice.to()).isEqualTo(CUSTOMER_SUCCESS);
		assertThat(notice.cc()).isEmpty();
		assertThat(notice.attachments()).isEmpty();
		assertThat(notice.subject()).isEqualTo("Asignaciones por terminar: BANESCO · 31/12/2026 (30 días)");
		NoticeContent content = notice.content();
		assertThat(content.title()).isEqualTo("Asignaciones por terminar");
		assertThat(content.intro()).isEqualTo("Estas asignaciones de BANESCO terminan el 31/12/2026 (30 días). "
				+ "Planea con el cliente la continuidad del servicio.");
		assertThat(content.columns()).containsExactly("Colaborador", "N° de empleado", "Proyecto", "Líder NPD",
				"Fin de asignación", "Días restantes");
		assertThat(content.rows())
			.containsExactly(List.of("Ana Torres", "E-1", "Portal", "Lorena Batista", "31/12/2026", "30 días"));
		assertThat(content.actionText()).isEqualTo("Ver arribos próximos");
		assertThat(content.actionUrl()).isEqualTo("https://npd.example.com/arribos-proximos");
	}

	/** SCRUM-313 CA-05: without Customer Success users it goes to Operations, marked; no button without URL. */
	@Test
	void goesToOperationsWithoutCustomerSuccess() {
		due(assignment(1, "Ana Torres", 7, "Portal", 15));

		NoticeCandidate notice = rule(List.of(), "").dueOn(TODAY).getFirst();

		assertThat(notice.to()).isEqualTo(OPERATIONS);
		assertThat(notice.subject())
			.isEqualTo("[Sin destinatario de Customer Success] Asignaciones por terminar: BANESCO · 16/12/2026 (15 días)");
		assertThat(notice.content().actionUrl()).isNull();
	}

	/** SCRUM-313 CA-06: with no user at all the reminder is still built, with no recipient, so it is logged. */
	@Test
	void hasNoRecipientWithoutUsers() {
		due(assignment(1, "Ana Torres", 7, "Portal", 15));

		assertThat(rule(List.of(), List.of(), "").dueOn(TODAY).getFirst().to()).isEmpty();
	}

	/** The later reminders name the real days left, also one day and the end date itself; no lead shows «—». */
	@Test
	void namesTheDaysLeftOfTheLaterReminders() {
		due(assignment(1, "Ana", 7, "Portal", 1), new AssignmentEndingResource(2, "E-2", "Beto", 8, "TIGO", 20,
				"Soporte", null, TODAY));

		List<NoticeCandidate> notices = rule(CUSTOMER_SUCCESS, "").dueOn(TODAY);

		assertThat(notices).extracting(NoticeCandidate::step, NoticeCandidate::subject)
			.containsExactly(tuple(3, "Asignaciones por terminar: BANESCO · 02/12/2026 (1 día)"),
					tuple(3, "Asignaciones por terminar: TIGO · 01/12/2026 (hoy)"));
		assertThat(notices.getLast().content().rows().getFirst()).containsExactly("Beto", "E-2", "Soporte", "—",
				"01/12/2026", "hoy");
	}

	/** A group whose reminder cannot be built (here, without end date) does not stop the others. */
	@Test
	void oneBadGroupDoesNotHideTheOthers() {
		due(assignment(1, "Ana", 7, "Portal", 20),
				new AssignmentEndingResource(9, "E-9", "Roto", 9, "ROTO", 30, "Roto", null, null),
				assignment(2, "Beto", 8, "Soporte", 25));

		assertThat(rule(CUSTOMER_SUCCESS, "").dueOn(TODAY)).extracting(NoticeCandidate::subjectKey)
			.containsExactly("client:7", "client:8");
	}

	/** Nothing ending in the window gives no reminder and no error; the type is ASSIGNMENT_END. */
	@Test
	void givesNothingWithoutAssignments() {
		due();

		assertThat(rule(CUSTOMER_SUCCESS, "").dueOn(TODAY)).isEmpty();
		assertThat(rule(CUSTOMER_SUCCESS, "").type()).isEqualTo(NoticeType.ASSIGNMENT_END);
	}

	private void due(AssignmentEndingResource... assignments) {
		when(resources.assignmentsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of(assignments));
	}

	private AssignmentEndRule rule(List<String> customerSuccess, String frontendUrl) {
		return rule(customerSuccess, OPERATIONS, frontendUrl);
	}

	private AssignmentEndRule rule(List<String> customerSuccess, List<String> operations, String frontendUrl) {
		when(recipients.of(NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS)).thenReturn(customerSuccess);
		when(recipients.of(NoticeType.ASSIGNMENT_END, Role.OPERATIONS_ADMINISTRATOR)).thenReturn(operations);
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);
		when(settings.sendDays(NoticeType.ASSIGNMENT_END)).thenReturn(List.of(30, 15, 7));
		return new AssignmentEndRule(resources, settings, recipients,
				new NoticeLinkProperties(frontendUrl), messages);
	}

	/** SCRUM-59 CA-06: the preview is the soonest client and date, with everyone ending that day there. */
	@Test
	void previewsTheSoonestClientAndDate() {
		when(resources.assignmentsEndingBetween(TODAY, TODAY.plusDays(365))).thenReturn(List.of(
				assignment(1, "Ana Torres", 7, "DEYEL", 60), assignment(2, "Luis Barría", 7, "DEYEL", 60),
				assignment(3, "Iván Castellón", 8, "Tigo", 60), assignment(4, "Ana Ruiz", 7, "DEYEL", 90)));
		AssignmentEndRule rule = rule(CUSTOMER_SUCCESS, "");

		assertThat(rule.preview(TODAY)).hasValueSatisfying(notice -> {
			assertThat(notice.subjectKey()).isEqualTo("client:7");
			assertThat(notice.content().rows()).hasSize(2);
			assertThat(notice.subject()).contains("30 días");
		});
		when(resources.assignmentsEndingBetween(TODAY, TODAY.plusDays(365))).thenReturn(List.of());
		assertThat(rule.preview(TODAY)).isEmpty();
	}

	private static AssignmentEndingResource assignment(long id, String name, long clientId, String project,
			long daysLeft) {
		String client = clientId == 7 ? "BANESCO" : "TIGO";
		return new AssignmentEndingResource(id, "E-" + id, name, clientId, client, 10 + id, project, "Lorena Batista",
				TODAY.plusDays(daysLeft));
	}

}
