package com.npdinfosgroup.api.history.service.validator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.history.dto.request.LogIncidentCommand;
import com.npdinfosgroup.api.history.dto.request.ValidIncident;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Component;

/**
 * Checks an incident before it is saved (SCRUM-251 CA-02): the title, the type, the severity and the
 * description are required; the texts have a maximum length counted after trimming, and the type and the
 * severity must be one of their codes. Every invalid field is reported at once, so the form can highlight
 * them all.
 * <p>
 * The type and the severity arrive as text, not as enums: an unknown code is then a problem of its field,
 * reported with the others, instead of an unreadable body. There is no date to check: the incident always
 * takes the day it is logged.
 */
@Component
public class IncidentRequestValidator {

	/** Scope of the field messages of this form ({@code validation.incident.<field>.<CODE>}). */
	public static final String MESSAGE_SCOPE = "incident";

	static final int TITLE_MAX_LENGTH = 50;

	static final int DESCRIPTION_MAX_LENGTH = 200;

	/**
	 * Validates an incident, trims its texts and turns its codes into their values.
	 *
	 * @param command the incident to log, as sent
	 * @return the incident ready to save
	 * @throws ValidationException with every invalid field, when there is at least one
	 */
	public ValidIncident validate(LogIncidentCommand command) {
		String title = EntryTextRules.strip(command.title());
		String description = EntryTextRules.strip(command.description());
		List<FieldProblem> problems = new ArrayList<>();
		EntryTextRules.checkText("title", title, TITLE_MAX_LENGTH, problems);
		Optional<IncidentType> type = code("type", command.type(), IncidentType.values(), problems);
		Optional<IncidentSeverity> severity = code("severity", command.severity(), IncidentSeverity.values(),
				problems);
		EntryTextRules.checkText("description", description, DESCRIPTION_MAX_LENGTH, problems);
		if (!problems.isEmpty()) {
			throw new ValidationException(MESSAGE_SCOPE, problems);
		}
		return new ValidIncident(command.employeeId(), title, type.orElseThrow(), severity.orElseThrow(), description,
				command.actor());
	}

	/**
	 * Finds the value of a code, which must match its name exactly; adds {@code REQUIRED} or
	 * {@code UNKNOWN_VALUE} when there is none.
	 */
	private static <E extends Enum<E>> Optional<E> code(String field, String code, E[] values,
			List<FieldProblem> problems) {
		if (code == null || code.isBlank()) {
			problems.add(FieldProblem.of(field, FieldErrorCode.REQUIRED));
			return Optional.empty();
		}
		Optional<E> value = Arrays.stream(values).filter(candidate -> candidate.name().equals(code)).findFirst();
		if (value.isEmpty()) {
			problems.add(FieldProblem.of(field, FieldErrorCode.UNKNOWN_VALUE));
		}
		return value;
	}

}
