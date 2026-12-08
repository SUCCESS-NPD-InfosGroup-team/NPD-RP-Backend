package com.npdinfosgroup.api.history.service;

import com.npdinfosgroup.api.history.dto.request.LogRecognitionCommand;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.service.validator.RecognitionRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logs the recognitions that NPD leads report by email for a collaborator (SCRUM-196, HU-02). Only the
 * Operations administrator logs them; {@code SecurityConfig} refuses the other roles.
 * <p>
 * A recognition is one row of the history, dated on the day it is logged (business time): the request has
 * no date. It is written in one transaction and flushed at once, so a failure leaves nothing saved.
 */
@Service
public class RecognitionService {

	private final HistoryEntryLogger logger;

	private final RecognitionRequestValidator validator;

	/**
	 * Creates the service.
	 *
	 * @param logger the collaborator checks, the date and the save shared by every logged entry
	 * @param validator the rules of the title and the description
	 */
	RecognitionService(HistoryEntryLogger logger, RecognitionRequestValidator validator) {
		this.logger = logger;
		this.validator = validator;
	}

	/**
	 * Logs a recognition in a collaborator's history.
	 * <p>
	 * The checks go from the collaborator to the form: an unknown collaborator first, then one on Baja, then
	 * the fields, so a person who left is reported before any typing mistake.
	 *
	 * @param command the collaborator, the title, the description and who logs it
	 * @return the saved entry, as the timeline shows it, with today's date and when it was logged
	 * @throws NotFoundException if the collaborator does not exist
	 * @throws ApiException {@link ErrorCode#COLLABORATOR_TERMINATED} if the collaborator is on Baja
	 * @throws ValidationException with every invalid field
	 */
	@Transactional
	public TimelineEntryResponse log(LogRecognitionCommand command) {
		logger.requireLoggable(command.employeeId());
		LogRecognitionCommand recognition = validator.validate(command);
		HistoryEntry entry = new HistoryEntry();
		entry.setEmployeeId(recognition.employeeId());
		entry.setType(HistoryEntryType.RECOGNITION);
		entry.setTitle(recognition.title());
		entry.setDescription(recognition.description());
		entry.setCreatedBy(recognition.actor());
		return logger.save(entry);
	}

}
