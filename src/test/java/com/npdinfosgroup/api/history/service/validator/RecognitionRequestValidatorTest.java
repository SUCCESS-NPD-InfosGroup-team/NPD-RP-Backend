package com.npdinfosgroup.api.history.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Locale;

import com.npdinfosgroup.api.history.dto.request.LogRecognitionCommand;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The fields of "Registrar reconocimiento" (SCRUM-196 CA-02): required title and description, 50 and 200
 * characters at most after trimming, every invalid field at once.
 */
class RecognitionRequestValidatorTest {

	private static final String ACTOR = "operations-administrator.user";

	private final RecognitionRequestValidator validator = new RecognitionRequestValidator();

	/** Missing, empty and blank texts are all "required", and both fields come in the same error. */
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "\t\n" })
	void requiresTitleAndDescription(String text) {
		assertThatExceptionOfType(ValidationException.class).isThrownBy(() -> validator.validate(command(text, text)))
			.satisfies(ex -> {
				assertThat(ex.getScope()).isEqualTo("recognition");
				assertThat(ex.getProblems()).containsExactly(FieldProblem.of("title", FieldErrorCode.REQUIRED),
						FieldProblem.of("description", FieldErrorCode.REQUIRED));
			});
	}

	/** The limits are inclusive: 50 and 200 pass, 51 and 201 are too long. */
	@Test
	void limitsTheLengthOfEachField() {
		LogRecognitionCommand atLimit = validator.validate(command("t".repeat(50), "d".repeat(200)));
		assertThat(atLimit.title()).hasSize(50);
		assertThat(atLimit.description()).hasSize(200);

		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command("t".repeat(51), "d".repeat(201))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("title", FieldErrorCode.TOO_LONG),
					FieldProblem.of("description", FieldErrorCode.TOO_LONG)));
	}

	/** A missing title and a too long description are reported together. */
	@Test
	void reportsDifferentProblemsTogether() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(" ", "d".repeat(201))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("title", FieldErrorCode.REQUIRED),
					FieldProblem.of("description", FieldErrorCode.TOO_LONG)));
	}

	/** Spaces at both ends do not count toward the limit and are not saved; the rest is kept. */
	@Test
	void trimsTheTexts() {
		LogRecognitionCommand trimmed = validator.validate(
				new LogRecognitionCommand(7L, "  " + "t".repeat(50) + "  ", "\n Buen trabajo con Banesco. \t", ACTOR));

		assertThat(trimmed).isEqualTo(
				new LogRecognitionCommand(7L, "t".repeat(50), "Buen trabajo con Banesco.", ACTOR));
	}

	/** Each field has its Spanish message for "too long"; "required" uses the default one. */
	@Test
	void hasTheSpanishMessages() {
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);

		assertThat(messages.getMessage("validation.recognition.title.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("El título puede tener hasta 50 caracteres.");
		assertThat(messages.getMessage("validation.recognition.description.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("La descripción puede tener hasta 200 caracteres.");
		assertThat(messages.getMessage("validation.REQUIRED", null, Locale.ROOT))
			.isEqualTo("Este dato es obligatorio.");
	}

	private static LogRecognitionCommand command(String title, String description) {
		return new LogRecognitionCommand(7L, title, description, ACTOR);
	}

}
