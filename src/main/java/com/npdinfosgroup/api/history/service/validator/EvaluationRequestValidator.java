package com.npdinfosgroup.api.history.service.validator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.request.ValidEvaluation;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Component;

/**
 * Checks an evaluation before it is saved (SCRUM-249 CA-02): the Talent Review and the rating are required,
 * the Talent Review must be an active value of its catalog and the rating a whole number from 1 to 5; the
 * comment and the feedback source are optional, with a maximum length counted after trimming. Every invalid
 * field is reported at once, so the form can highlight them all.
 * <p>
 * The rating arrives as {@link BigDecimal}, not as a whole number: Jackson would turn {@code 4.5} into
 * {@code 4} without saying so, while here it is refused. An inactive Talent Review is reported as unknown,
 * like one that does not exist, because the form only offers the active ones. There is no date or kind to
 * check: the evaluation takes the day it is logged, and the service decides its kind.
 */
@Component
public class EvaluationRequestValidator {

	/** Scope of the field messages of this form ({@code validation.evaluation.<field>.<CODE>}). */
	public static final String MESSAGE_SCOPE = "evaluation";

	static final int COMMENT_MAX_LENGTH = 200;

	static final int FEEDBACK_SOURCE_MAX_LENGTH = 50;

	private static final BigDecimal LOWEST_RATING = BigDecimal.ONE;

	private static final BigDecimal HIGHEST_RATING = BigDecimal.valueOf(5);

	private final CatalogService catalogs;

	/**
	 * Creates the validator.
	 *
	 * @param catalogs the planner catalogs, to know whether the Talent Review can be chosen
	 */
	public EvaluationRequestValidator(CatalogService catalogs) {
		this.catalogs = catalogs;
	}

	/**
	 * Validates an evaluation, trims its texts and turns its rating into a whole number. Reads the Talent
	 * Review catalog inside the caller's transaction.
	 *
	 * @param command the evaluation to log, as sent
	 * @return the evaluation ready to save, with blank optional texts as {@code null}
	 * @throws ValidationException with every invalid field, when there is at least one
	 */
	public ValidEvaluation validate(LogEvaluationCommand command) {
		String comment = blankToNull(EntryTextRules.strip(command.comment()));
		String feedbackSource = blankToNull(EntryTextRules.strip(command.feedbackSource()));
		List<FieldProblem> problems = new ArrayList<>();
		checkTalentReview(command.talentReviewId(), problems);
		checkRating(command.rating(), problems);
		EntryTextRules.checkOptionalText("comment", comment, COMMENT_MAX_LENGTH, problems);
		EntryTextRules.checkOptionalText("feedbackSource", feedbackSource, FEEDBACK_SOURCE_MAX_LENGTH, problems);
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, problems);
		}
		return new ValidEvaluation(command.employeeId(), command.talentReviewId(),
				command.rating().shortValueExact(), comment, feedbackSource, command.actor());
	}

	/**
	 * Adds {@code REQUIRED} when there is no Talent Review, and {@code UNKNOWN_ID} when it does not exist or is
	 * inactive.
	 */
	private void checkTalentReview(Short id, List<FieldProblem> problems) {
		if (id == null) {
			problems.add(FieldProblem.of("talentReviewId", FieldErrorCode.REQUIRED));
		}
		else if (!catalogs.findActive(Catalog.TALENT_REVIEWS, id).orElse(false)) {
			problems.add(FieldProblem.of("talentReviewId", FieldErrorCode.UNKNOWN_ID));
		}
	}

	/**
	 * Adds {@code REQUIRED} when there is no rating, and {@code UNKNOWN_VALUE} when it has decimals or is
	 * outside 1 to 5. {@code 4.0} is accepted as {@code 4}.
	 */
	private static void checkRating(BigDecimal rating, List<FieldProblem> problems) {
		if (rating == null) {
			problems.add(FieldProblem.of("rating", FieldErrorCode.REQUIRED));
		}
		else if (rating.compareTo(LOWEST_RATING) < 0 || rating.compareTo(HIGHEST_RATING) > 0
				|| rating.stripTrailingZeros().scale() > 0) {
			problems.add(FieldProblem.of("rating", FieldErrorCode.UNKNOWN_VALUE));
		}
	}

	/** An empty optional text is stored as {@code null}, the same as one that was not sent. */
	private static String blankToNull(String text) {
		return text == null || text.isEmpty() ? null : text;
	}

}
