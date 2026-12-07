package com.npdinfosgroup.api.history.service.validator;

import java.util.ArrayList;
import java.util.List;

import com.npdinfosgroup.api.history.dto.request.LogRecognitionCommand;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Component;

/**
 * Checks a recognition before it is saved (SCRUM-196 CA-02): the title and the description are required
 * and have a maximum length, counted after trimming the spaces at both ends. Every invalid field is
 * reported at once, so the form can highlight them all.
 * <p>
 * The limits are rules of the API, smaller than the columns of {@code history_entry}, so they can change
 * without a migration. There is no date to check: the recognition always takes the day it is logged.
 */
@Component
public class RecognitionRequestValidator {

	/** Scope of the field messages of this form ({@code validation.recognition.<field>.<CODE>}). */
	public static final String MESSAGE_SCOPE = "recognition";

	static final int TITLE_MAX_LENGTH = 50;

	static final int DESCRIPTION_MAX_LENGTH = 200;

	private static final String TITLE = "title";

	private static final String DESCRIPTION = "description";

	/**
	 * Validates a recognition and trims its texts.
	 *
	 * @param command the recognition to log
	 * @return the same recognition with its title and description trimmed, ready to save
	 * @throws ValidationException with every invalid field, when there is at least one
	 */
	public LogRecognitionCommand validate(LogRecognitionCommand command) {
		String title = trim(command.title());
		String description = trim(command.description());
		List<FieldProblem> problems = new ArrayList<>();
		check(TITLE, title, TITLE_MAX_LENGTH, problems);
		check(DESCRIPTION, description, DESCRIPTION_MAX_LENGTH, problems);
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, problems);
		}
		return new LogRecognitionCommand(command.employeeId(), title, description, command.actor());
	}

	private static String trim(String text) {
		return text == null ? null : text.strip();
	}

	private static void check(String field, String value, int maxLength, List<FieldProblem> problems) {
		if (value == null || value.isEmpty()) {
			problems.add(FieldProblem.of(field, FieldErrorCode.REQUIRED));
		}
		else if (value.length() > maxLength) {
			problems.add(FieldProblem.of(field, FieldErrorCode.TOO_LONG));
		}
	}

}
