package com.npdinfosgroup.api.history.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.request.ValidEvaluation;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The fields of the "Evaluación" tab (SCRUM-249 CA-02): a required active Talent Review, a required whole
 * rating from 1 to 5, an optional comment of 200 characters and feedback source of 50 after trimming, and
 * every invalid field at once. The catalog is mocked: Talent Review 2 is active, 9 inactive, 99 unknown.
 */
@ExtendWith(MockitoExtension.class)
class EvaluationRequestValidatorTest {

	private static final String ACTOR = "operations-administrator.user";

	private static final short ACTIVE = 2;

	private static final short INACTIVE = 9;

	private static final short UNKNOWN = 99;

	@Mock
	private CatalogService catalogs;

	private EvaluationRequestValidator validator;

	@BeforeEach
	void setUp() {
		lenient().when(catalogs.findActive(Catalog.TALENT_REVIEWS, ACTIVE)).thenReturn(Optional.of(true));
		validator = new EvaluationRequestValidator(catalogs);
	}

	/** Without Talent Review and rating, both are required, in one error; the catalog is not read. */
	@Test
	void requiresTheTalentReviewAndTheRating() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(null, null, null, null)))
			.satisfies(ex -> {
				assertThat(ex.getScope()).isEqualTo("evaluation");
				assertThat(ex.getProblems()).containsExactly(
						FieldProblem.of("talentReviewId", FieldErrorCode.REQUIRED),
						FieldProblem.of("rating", FieldErrorCode.REQUIRED));
			});
		verifyNoInteractions(catalogs);
	}

	/** A Talent Review that does not exist and an inactive one are both unknown. */
	@Test
	void refusesAnUnknownOrInactiveTalentReview() {
		when(catalogs.findActive(Catalog.TALENT_REVIEWS, UNKNOWN)).thenReturn(Optional.empty());
		when(catalogs.findActive(Catalog.TALENT_REVIEWS, INACTIVE)).thenReturn(Optional.of(false));

		for (short id : new short[] { UNKNOWN, INACTIVE }) {
			assertThatExceptionOfType(ValidationException.class)
				.isThrownBy(() -> validator.validate(command(id, "4", null, null)))
				.satisfies(ex -> assertThat(ex.getProblems())
					.containsExactly(FieldProblem.of("talentReviewId", FieldErrorCode.UNKNOWN_ID)));
		}
	}

	/**
	 * A rating with decimals or outside 1 to 5 is not one of the values.
	 *
	 * @param rating the rating sent
	 */
	@ParameterizedTest
	@ValueSource(strings = { "0", "6", "4.5", "-1", "1e3" })
	void refusesARatingOutsideTheScale(String rating) {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(ACTIVE, rating, null, null)))
			.satisfies(ex -> assertThat(ex.getProblems())
				.containsExactly(FieldProblem.of("rating", FieldErrorCode.UNKNOWN_VALUE)));
	}

	/**
	 * Every whole rating of the scale is accepted, also written with zero decimals.
	 *
	 * @param rating the rating sent
	 */
	@ParameterizedTest
	@ValueSource(strings = { "1", "3", "5", "4.0", "2.00" })
	void acceptsAWholeRatingOfTheScale(String rating) {
		assertThat(validator.validate(command(ACTIVE, rating, null, null)).rating())
			.isEqualTo(new BigDecimal(rating).shortValueExact());
	}

	/** The limits are inclusive and counted after trimming: 200 and 50 pass, 201 and 51 are too long. */
	@Test
	void limitsTheLengthOfTheTexts() {
		ValidEvaluation atLimit = validator
			.validate(command(ACTIVE, "3", "  " + "c".repeat(200) + " ", "\t" + "f".repeat(50) + "\n"));
		assertThat(atLimit.comment()).hasSize(200);
		assertThat(atLimit.feedbackSource()).hasSize(50);

		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(ACTIVE, "3", "c".repeat(201), "f".repeat(51))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("comment", FieldErrorCode.TOO_LONG),
					FieldProblem.of("feedbackSource", FieldErrorCode.TOO_LONG)));
	}

	/**
	 * The optional texts may be missing, empty or blank, and are then stored as {@code null}.
	 *
	 * @param text the text sent for both
	 */
	@ParameterizedTest
	@ValueSource(strings = { "", "   ", "\t\n" })
	void storesBlankOptionalTextsAsNull(String text) {
		ValidEvaluation evaluation = validator.validate(command(ACTIVE, "5", text, text));

		assertThat(evaluation.comment()).isNull();
		assertThat(evaluation.feedbackSource()).isNull();
	}

	/** Different problems of different fields are reported together. */
	@Test
	void reportsDifferentProblemsTogether() {
		when(catalogs.findActive(any(), any())).thenReturn(Optional.empty());

		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validate(command(UNKNOWN, "4.5", "c".repeat(201), "f".repeat(51))))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("talentReviewId", FieldErrorCode.UNKNOWN_ID),
					FieldProblem.of("rating", FieldErrorCode.UNKNOWN_VALUE),
					FieldProblem.of("comment", FieldErrorCode.TOO_LONG),
					FieldProblem.of("feedbackSource", FieldErrorCode.TOO_LONG)));
	}

	/** The texts are trimmed and the rating becomes a whole number; the rest is kept. */
	@Test
	void returnsTheEvaluationReadyToSave() {
		ValidEvaluation evaluation = validator.validate(new LogEvaluationCommand(7L, ACTIVE, new BigDecimal("4"),
				"\n Se adaptó rápido. \t", " Coordinación de QA ", ACTOR));

		assertThat(evaluation).isEqualTo(new ValidEvaluation(7L, ACTIVE, (short) 4, "Se adaptó rápido.",
				"Coordinación de QA", ACTOR));
	}

	/** Each field has its Spanish message. */
	@Test
	void hasTheSpanishMessages() {
		ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
		messages.setBasename("messages");
		messages.setDefaultEncoding("UTF-8");
		messages.setFallbackToSystemLocale(false);

		assertThat(messages.getMessage("validation.evaluation.talentReviewId.REQUIRED", null, Locale.ROOT))
			.isEqualTo("Selecciona el resultado de Talent Review.");
		assertThat(messages.getMessage("validation.evaluation.talentReviewId.UNKNOWN_ID", null, Locale.ROOT))
			.isEqualTo("Selecciona un resultado de Talent Review de la lista.");
		assertThat(messages.getMessage("validation.evaluation.rating.REQUIRED", null, Locale.ROOT))
			.isEqualTo("Selecciona una calificación.");
		assertThat(messages.getMessage("validation.evaluation.rating.UNKNOWN_VALUE", null, Locale.ROOT))
			.isEqualTo("La calificación debe ser un número entero de 1 a 5.");
		assertThat(messages.getMessage("validation.evaluation.comment.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("El comentario puede tener hasta 200 caracteres.");
		assertThat(messages.getMessage("validation.evaluation.feedbackSource.TOO_LONG", null, Locale.ROOT))
			.isEqualTo("Quién dio la retroalimentación puede tener hasta 50 caracteres.");
	}

	private static LogEvaluationCommand command(Short talentReviewId, String rating, String comment,
			String feedbackSource) {
		return new LogEvaluationCommand(7L, talentReviewId, rating == null ? null : new BigDecimal(rating), comment,
				feedbackSource, ACTOR);
	}

}
