package com.npdinfosgroup.api.history.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Locale;

import com.npdinfosgroup.api.history.dto.request.LogIncidentCommand;
import com.npdinfosgroup.api.history.dto.request.ValidIncident;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The fields of the "Incidente" tab (SCRUM-251 CA-02): required title, type, severity and description; the
 * texts 50 and 200 characters at most after trimming; the codes from their lists; every invalid field at once.
 */
class IncidentRequestValidatorTest {

	private static final String ACTOR = "operations-administrator.user";

	private final IncidentRequestValidator validator = new IncidentRequestValidator();

	/** Missing, empty and blank values are all "required", and the four fields come in the same error. */
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "\t\n" })
	void requiresEveryField(String text) {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(text, text, text, text)))
			.satisfies(ex -> {
				assertThat(ex.getScope()).isEqualTo("incident");
				assertThat(ex.getProblems()).containsExactly(FieldProblem.of("title", FieldErrorCode.REQUIRED),
						FieldProblem.of("type", FieldErrorCode.REQUIRED),
						FieldProblem.of("severity", FieldErrorCode.REQUIRED),
						FieldProblem.of("description", FieldErrorCode.REQUIRED));
			});
	}

	/**
	 * A code outside its list is unknown; the match is exact, so a label or a lower-case code is too.
	 *
	 * @param code the code sent for both the type and the severity
	 */
	@ParameterizedTest
	@ValueSource(strings = { "Asistencia", "attendance", "Media", "low", "CRITICAL" })
	void refusesUnknownCodes(String code) {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command("Ausencia", code, code, "Sin aviso")))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("type", FieldErrorCode.UNKNOWN_VALUE),
					FieldProblem.of("severity", FieldErrorCode.UNKNOWN_VALUE)));
	}

	/**
	 * Every type is accepted, "Otro" included, with nothing more than the description.
	 *
	 * @param type the type sent
	 */
	@ParameterizedTest
	@EnumSource(IncidentType.class)
	void acceptsEveryType(IncidentType type) {
		assertThat(validator.validate(command("Ausencia", type.name(), "HIGH", "Llegó tarde.")).type()).isEqualTo(type);
	}

	/** The limits are inclusive: 50 and 200 pass, 51 and 201 are too long. */
	@Test
	void limitsTheLengthOfTheTexts() {
		ValidIncident atLimit = validator.validate(command("t".repeat(50), "CONDUCT", "LOW", "d".repeat(200)));
		assertThat(atLimit.title()).hasSize(50);
		assertThat(atLimit.description()).hasSize(200);

		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command("t".repeat(51), "CONDUCT", "LOW", "d".repeat(201))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("title", FieldErrorCode.TOO_LONG),
					FieldProblem.of("description", FieldErrorCode.TOO_LONG)));
	}

	/** Different problems of different fields are reported together. */
	@Test
	void reportsDifferentProblemsTogether() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(" ", "OTRO", null, "d".repeat(201))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("title", FieldErrorCode.REQUIRED),
					FieldProblem.of("type", FieldErrorCode.UNKNOWN_VALUE),
					FieldProblem.of("severity", FieldErrorCode.REQUIRED),
					FieldProblem.of("description", FieldErrorCode.TOO_LONG)));
	}

	/** The texts are trimmed and the codes become their values; the rest is kept. */
	@Test
	void returnsTheIncidentReadyToSave() {
		ValidIncident incident = validator.validate(new LogIncidentCommand(7L, "  " + "t".repeat(50) + "  ",
				"WORK_QUALITY", "MEDIUM", "\n Errores en la regresión. \t", ACTOR));

		assertThat(incident).isEqualTo(new ValidIncident(7L, "t".repeat(50), IncidentType.WORK_QUALITY,
				IncidentSeverity.MEDIUM, "Errores en la regresión.", ACTOR));
	}

	/** Each field has its Spanish message; a required text uses the default one. */
	@Test
	void hasTheSpanishMessages() {
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);

		assertThat(messages.getMessage("validation.incident.title.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("El título puede tener hasta 50 caracteres.");
		assertThat(messages.getMessage("validation.incident.description.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("La descripción puede tener hasta 200 caracteres.");
		assertThat(messages.getMessage("validation.incident.type.REQUIRED", null, Locale.ROOT))
			.isEqualTo("Selecciona el tipo de incidente.");
		assertThat(messages.getMessage("validation.incident.type.UNKNOWN_VALUE", null, Locale.ROOT))
			.isEqualTo("Selecciona un tipo: Asistencia, Conducta, Calidad del trabajo u Otro.");
		assertThat(messages.getMessage("validation.incident.severity.REQUIRED", null, Locale.ROOT))
			.isEqualTo("Selecciona la severidad.");
		assertThat(messages.getMessage("validation.incident.severity.UNKNOWN_VALUE", null, Locale.ROOT))
			.isEqualTo("Selecciona una severidad: Baja, Media o Alta.");
	}

	private static LogIncidentCommand command(String title, String type, String severity, String description) {
		return new LogIncidentCommand(7L, title, type, severity, description, ACTOR);
	}

}
