package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * The settings of the probation end notice and the history link ({@code docs/specs/SCRUM-243/design.md}
 * Decision 4): what makes the application refuse to start, and how the values are cleaned.
 */
class ProbationEndPropertiesTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

	private static final Validator VALIDATOR = FACTORY.getValidator();

	private static final String FORM = "formato-evaluacion-periodo-prueba.pdf";

	@AfterAll
	static void closeFactory() {
		FACTORY.close();
	}

	/** The defaults are valid, and the form shipped with the application exists. */
	@Test
	void acceptsTheDefaults() {
		assertThat(VALIDATOR.validate(new ProbationEndProperties(15, 7, FORM))).isEmpty();
	}

	/** Both thresholds must be positive. */
	@Test
	void requiresPositiveThresholds() {
		assertThat(VALIDATOR.validate(new ProbationEndProperties(0, 0, FORM)))
			.extracting(violation -> violation.getPropertyPath().toString())
			.containsExactlyInAnyOrder("firstNoticeDays", "resendEveryDays");
	}

	/** A form that is not a file under mail/attachments/ stops the startup; a blank one is refused too. */
	@Test
	void rejectsAMissingForm() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ProbationEndProperties(15, 7, "no-existe.pdf"))
			.withMessageContaining("no-existe.pdf");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new ProbationEndProperties(15, 7, "../application.properties"));
		assertThat(VALIDATOR.validate(new ProbationEndProperties(15, 7, " "))).isNotEmpty();
	}

	/** The history link of a collaborator, absent without a frontend URL. */
	@Test
	void buildsTheHistoryLink() {
		assertThat(new NoticeLinkProperties("https://npd.example.com/").historyUrl(12))
			.contains("https://npd.example.com/recursos/12/historial");
		assertThat(new NoticeLinkProperties("").historyUrl(12)).isEmpty();
	}

}
