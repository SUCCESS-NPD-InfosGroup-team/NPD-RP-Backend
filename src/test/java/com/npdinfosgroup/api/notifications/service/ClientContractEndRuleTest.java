package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.ContractEndingProject;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The client contract end notice of HE-04-HU-01 ({@code docs/specs/SCRUM-194/design.md}), with the projects
 * mocked and the real texts of {@code messages.properties}: the step for the days left, the recipients
 * with and without Sales, and the content of the e-mail.
 */
class ClientContractEndRuleTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

	private static final List<String> SALES = List.of("ventas@infosgroup.com");

	private static final List<String> OPERATIONS = List.of("operaciones.npd@infosgroup.com");

	private final ProjectQueryService projects = mock(ProjectQueryService.class);

	/** The step is the position of the notice: 1 from 30 to 16 days left, 2 from 15 down to the end date. */
	@ParameterizedTest
	@CsvSource({ "30, 1", "16, 1", "15, 2", "1, 2", "0, 2" })
	void givesTheStepForTheDaysLeft(long daysLeft, int step) {
		assertThat(rule(SALES, "").stepFor(daysLeft)).isEqualTo(step);
	}

	/** It asks for the projects ending from today to the first threshold, both included. */
	@Test
	void asksForTheProjectsUpToTheFirstThreshold() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of(project(1, 30)));

		assertThat(rule(SALES, "").dueOn(TODAY)).singleElement().satisfies(notice -> {
			assertThat(notice.subjectKey()).isEqualTo("project:1");
			assertThat(notice.dueDate()).isEqualTo(TODAY.plusDays(30));
			assertThat(notice.step()).isEqualTo(1);
		});
		assertThat(rule(SALES, "").type()).isEqualTo(NoticeType.CLIENT_CONTRACT_END);
	}

	/** Spec CA-01: to Sales, Operations in copy, naming the client, the project and the team size. */
	@Test
	void sendsToSalesWithOperationsInCopy() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of(project(1, 30)));

		NoticeCandidate notice = rule(SALES, "https://npd.example.com/").dueOn(TODAY).getFirst();

		assertThat(notice.to()).isEqualTo(SALES);
		assertThat(notice.cc()).isEqualTo(OPERATIONS);
		assertThat(notice.subject()).isEqualTo("Fin de contrato próximo: BANESCO · Portal (30 días)");
		assertThat(notice.attachments()).isEmpty();
		NoticeContent content = notice.content();
		assertThat(content.title()).isEqualTo("Un contrato con cliente está por terminar");
		assertThat(content.intro()).isEqualTo(
				"El contrato de BANESCO para el proyecto Portal termina el 31/12/2026 (30 días). Revisa la renovación con el cliente.");
		assertThat(content.columns()).containsExactly("Cliente", "Proyecto", "Fin de contrato", "Días restantes",
				"Colaboradores");
		assertThat(content.rows()).containsExactly(List.of("BANESCO", "Portal", "31/12/2026", "30 días", "4"));
		assertThat(content.actionText()).isEqualTo("Ver proyecto");
		assertThat(content.actionUrl()).isEqualTo("https://npd.example.com/proyectos/1");
	}

	/** Spec CA-02: the reminder names the real days left; one day and the end date itself read well. */
	@Test
	void namesTheDaysLeftOfTheReminder() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30)))
			.thenReturn(List.of(project(1, 15), project(2, 1), project(3, 0)));

		assertThat(rule(SALES, "").dueOn(TODAY)).extracting(NoticeCandidate::step, NoticeCandidate::subject)
			.containsExactly(tuple(2, "Fin de contrato próximo: BANESCO · Portal (15 días)"),
					tuple(2, "Fin de contrato próximo: BANESCO · Portal (1 día)"),
					tuple(2, "Fin de contrato próximo: BANESCO · Portal (hoy)"));
	}

	/** Spec CA-06: without Sales the notice goes to Operations only, marked in the subject. */
	@Test
	void goesToOperationsWhenThereIsNoSalesRecipient() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of(project(1, 20)));

		NoticeCandidate notice = rule(List.of(), "").dueOn(TODAY).getFirst();

		assertThat(notice.to()).isEqualTo(OPERATIONS);
		assertThat(notice.cc()).isEmpty();
		assertThat(notice.subject())
			.isEqualTo("[Sin destinatario de Sales] Fin de contrato próximo: BANESCO · Portal (20 días)");
	}

	/** Without a frontend URL there is no button. */
	@Test
	void hasNoButtonWithoutFrontendUrl() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of(project(1, 20)));

		NoticeContent content = rule(SALES, "").dueOn(TODAY).getFirst().content();

		assertThat(content.actionText()).isNull();
		assertThat(content.actionUrl()).isNull();
	}

	/**
	 * Spec CA-04: one notice per project, and a project whose notice cannot be built (here, one without
	 * its end date) does not stop the others.
	 */
	@Test
	void oneBadProjectDoesNotHideTheOthers() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30)))
			.thenReturn(List.of(project(1, 20), new ContractEndingProject(9, "BANESCO", "Roto", null, 0), project(2, 25)));

		assertThat(rule(SALES, "").dueOn(TODAY)).extracting(NoticeCandidate::subjectKey)
			.containsExactly("project:1", "project:2");
	}

	/** Nothing ending in the window gives no notice and no error (spec CA-05). */
	@Test
	void givesNothingWithoutProjects() {
		when(projects.contractsEndingBetween(TODAY, TODAY.plusDays(30))).thenReturn(List.of());

		assertThat(rule(SALES, "").dueOn(TODAY)).isEmpty();
	}

	private ClientContractEndRule rule(List<String> sales, String frontendUrl) {
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);
		return new ClientContractEndRule(projects, new ClientContractEndProperties(sales, OPERATIONS, 30, 15),
				new NoticeLinkProperties(frontendUrl), messages);
	}

	private static ContractEndingProject project(long id, long daysLeft) {
		return new ContractEndingProject(id, "BANESCO", "Portal", TODAY.plusDays(daysLeft), 4);
	}

}
