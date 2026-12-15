package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.npdinfosgroup.api.history.service.TimelineQueryService;
import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.ProbationEndingResource;
import com.npdinfosgroup.api.planner.service.ResourceSearchService;
import com.npdinfosgroup.api.shared.security.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The probation end notice of HE-04-HU-02 ({@code docs/specs/SCRUM-243/design.md}), with the planner and
 * history services mocked and the real texts of {@code messages.properties}: the step for the days left,
 * who is left out, the recipients by role with the users mocked (SCRUM-313), the attachment and the
 * content of the e-mail.
 */
class ProbationEndRuleTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

	private static final List<String> OPERATIONS = List.of("operaciones.npd@infosgroup.com");

	private static final String FORM = "formato-evaluacion-periodo-prueba.pdf";

	private final ResourceSearchService resources = mock(ResourceSearchService.class);

	private final TimelineQueryService timeline = mock(TimelineQueryService.class);

	private final NoticeRecipients recipients = mock(NoticeRecipients.class);

	private final NoticeSettingsService settings = mock(NoticeSettingsService.class);

	/** One step more every 7 days: 1 from 15 to 9 days left, 2 from 8 to 2, 3 from 1 to day 90 itself. */
	@ParameterizedTest
	@CsvSource({ "15, 1", "9, 1", "8, 2", "2, 2", "1, 3", "0, 3" })
	void givesTheStepForTheDaysLeft(long daysLeft, int step) {
		assertThat(rule("").stepFor(daysLeft)).isEqualTo(step);
	}

	/** It asks for the people whose day 90 is from today to the first threshold, both included. */
	@Test
	void asksForThePeopleUpToTheFirstThreshold() {
		due(person(1, 15, "Lorena Batista"));

		assertThat(rule("").dueOn(TODAY)).singleElement().satisfies(notice -> {
			assertThat(notice.subjectKey()).isEqualTo("employee:1");
			assertThat(notice.dueDate()).isEqualTo(TODAY.plusDays(15));
			assertThat(notice.step()).isEqualTo(1);
		});
		assertThat(rule("").type()).isEqualTo(NoticeType.PROBATION_END);
	}

	/** Spec CA-01, CA-07, CA-09: to Operations only, naming the person and the lead, with the form attached. */
	@Test
	void sendsToOperationsWithTheFormAttached() {
		due(person(1, 15, "Lorena Batista"));

		NoticeCandidate notice = rule("https://npd.example.com").dueOn(TODAY).getFirst();

		assertThat(notice.to()).isEqualTo(OPERATIONS);
		assertThat(notice.cc()).isEmpty();
		assertThat(notice.attachments()).containsExactly(FORM);
		assertThat(notice.subject()).isEqualTo("Fin de periodo de prueba: Ana Torres (15 días)");
		NoticeContent content = notice.content();
		assertThat(content.title()).isEqualTo("Un periodo de prueba está por terminar");
		assertThat(content.intro()).isEqualTo("El periodo de prueba de Ana Torres termina el 16/12/2026 (15 días). "
				+ "Pide la evaluación a su líder NPD, Lorena Batista, y regístrala en el historial.");
		assertThat(content.columns()).containsExactly("Colaborador", "N° de empleado", "Cliente", "Proyecto",
				"Líder NPD", "Día 90", "Días restantes");
		assertThat(content.rows()).containsExactly(
				List.of("Ana Torres", "E-1", "BANESCO", "Portal", "Lorena Batista", "16/12/2026", "15 días"));
		assertThat(content.actionText()).isEqualTo("Registrar evaluación");
		assertThat(content.actionUrl()).isEqualTo("https://npd.example.com/recursos/1/historial");
	}

	/** Spec CA-04: without a lead it is still sent, saying so in the subject and the text; «—» in the table. */
	@Test
	void saysWhenThereIsNoLead() {
		due(new ProbationEndingResource(1, "E-1", "Ana Torres", null, null, null, TODAY.plusDays(8)));

		NoticeCandidate notice = rule("").dueOn(TODAY).getFirst();

		assertThat(notice.subject()).isEqualTo("Fin de periodo de prueba: Ana Torres (8 días) · sin líder asignado");
		assertThat(notice.content().intro()).contains("No tiene líder NPD asignado");
		assertThat(notice.content().rows().getFirst()).containsExactly("Ana Torres", "E-1", "—", "—", "—",
				"09/12/2026", "8 días");
		assertThat(notice.content().actionUrl()).isNull();
	}

	/** Spec CA-03: the resends name the real days left, also one day and day 90 itself. */
	@Test
	void namesTheDaysLeftOfTheResends() {
		due(person(1, 8, "Lorena"), person(2, 1, "Lorena"), person(3, 0, "Lorena"));

		assertThat(rule("").dueOn(TODAY)).extracting(NoticeCandidate::step, NoticeCandidate::subject)
			.containsExactly(tuple(2, "Fin de periodo de prueba: Ana Torres (8 días)"),
					tuple(3, "Fin de periodo de prueba: Ana Torres (1 día)"),
					tuple(3, "Fin de periodo de prueba: Ana Torres (hoy)"));
	}

	/** Spec CA-03: who already has the probation evaluation logged gets no more notices. */
	@Test
	void leavesOutWhoIsAlreadyEvaluated() {
		due(person(1, 10, "Lorena"), person(2, 10, "Lorena"));
		when(timeline.withProbationEvaluation(List.of(1L, 2L))).thenReturn(Set.of(1L));

		assertThat(rule("").dueOn(TODAY)).extracting(NoticeCandidate::subjectKey).containsExactly("employee:2");
	}

	/** A person whose notice cannot be built (here, without day 90) does not stop the others. */
	@Test
	void oneBadPersonDoesNotHideTheOthers() {
		due(person(1, 10, "Lorena"), new ProbationEndingResource(9, "E-9", "Roto", null, null, null, null),
				person(2, 12, "Lorena"));

		assertThat(rule("").dueOn(TODAY)).extracting(NoticeCandidate::subjectKey)
			.containsExactly("employee:1", "employee:2");
	}

	/** SCRUM-313 CA-06: with no Operations user the notice is still built, with no recipient, so it is logged. */
	@Test
	void hasNoRecipientWithoutOperationsUsers() {
		due(person(1, 10, "Lorena"));

		assertThat(rule(List.of(), "").dueOn(TODAY).getFirst().to()).isEmpty();
	}

	/** Nobody due gives no notice, and the history is not even asked. */
	@Test
	void givesNothingWithoutPeople() {
		when(resources.probationEndingBetween(TODAY, TODAY.plusDays(15))).thenReturn(List.of());

		assertThat(rule("").dueOn(TODAY)).isEmpty();
		verify(timeline, never()).withProbationEvaluation(any());
	}

	private void due(ProbationEndingResource... people) {
		when(resources.probationEndingBetween(TODAY, TODAY.plusDays(15))).thenReturn(List.of(people));
		when(timeline.withProbationEvaluation(any())).thenReturn(Set.of());
	}

	private ProbationEndRule rule(String frontendUrl) {
		return rule(OPERATIONS, frontendUrl);
	}

	private ProbationEndRule rule(List<String> operations, String frontendUrl) {
		when(recipients.of(NoticeType.PROBATION_END, Role.OPERATIONS_ADMINISTRATOR)).thenReturn(operations);
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);
		when(settings.sendDays(NoticeType.PROBATION_END)).thenReturn(List.of(15));
		return new ProbationEndRule(resources, timeline, new ProbationEndProperties(7, FORM), settings, recipients,
				new NoticeLinkProperties(frontendUrl), messages);
	}

	/** SCRUM-59 CA-06: the preview is the soonest period without evaluation, as on its first notice. */
	@Test
	void previewsTheSoonestPeriodWithoutEvaluation() {
		when(resources.probationEndingBetween(TODAY, TODAY.plusDays(365)))
			.thenReturn(List.of(person(1, 5, "Lorena Batista"), person(2, 40, "Lorena Batista")));
		when(timeline.withProbationEvaluation(List.of(1L, 2L))).thenReturn(Set.of(1L));

		assertThat(rule("").preview(TODAY)).hasValueSatisfying(notice -> {
			assertThat(notice.subjectKey()).isEqualTo("employee:2");
			assertThat(notice.subject()).contains("15 días");
		});
	}

	private static ProbationEndingResource person(long id, long daysLeft, String lead) {
		return new ProbationEndingResource(id, "E-1", "Ana Torres", "BANESCO", "Portal", lead,
				TODAY.plusDays(daysLeft));
	}

}
