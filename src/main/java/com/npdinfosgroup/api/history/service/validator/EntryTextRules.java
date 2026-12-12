package com.npdinfosgroup.api.history.service.validator;

import java.util.List;

import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;

/**
 * The rules every text of a logged history entry follows (recognitions, incidents, evaluations): the spaces
 * at both ends are removed, and the text has a maximum length counted after removing them. A required text
 * uses {@link #checkText}, an optional one {@link #checkOptionalText}. Shared so that every entry form
 * reports the same codes.
 */
final class EntryTextRules {

	private EntryTextRules() {
	}

	/**
	 * Removes the spaces at both ends.
	 *
	 * @param text the text as sent, possibly {@code null}
	 * @return the text without leading or trailing spaces, or {@code null}
	 */
	static String strip(String text) {
		return text == null ? null : text.strip();
	}

	/**
	 * Adds the problem of a stripped text, if it has one: {@code REQUIRED} when missing or empty,
	 * {@code TOO_LONG} over the limit.
	 *
	 * @param field name of the field in the form
	 * @param value the stripped text
	 * @param maxLength the most characters allowed
	 * @param problems where the problem is added
	 */
	static void checkText(String field, String value, int maxLength, List<FieldProblem> problems) {
		if (value == null || value.isEmpty()) {
			problems.add(FieldProblem.of(field, FieldErrorCode.REQUIRED));
		}
		else if (value.length() > maxLength) {
			problems.add(FieldProblem.of(field, FieldErrorCode.TOO_LONG));
		}
	}

	/**
	 * Adds the problem of a stripped optional text, if it has one: only {@code TOO_LONG} over the limit,
	 * because a missing or empty text is allowed.
	 *
	 * @param field name of the field in the form
	 * @param value the stripped text, possibly {@code null}
	 * @param maxLength the most characters allowed
	 * @param problems where the problem is added
	 */
	static void checkOptionalText(String field, String value, int maxLength, List<FieldProblem> problems) {
		if (value != null && value.length() > maxLength) {
			problems.add(FieldProblem.of(field, FieldErrorCode.TOO_LONG));
		}
	}

}
