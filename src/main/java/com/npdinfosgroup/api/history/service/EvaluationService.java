package com.npdinfosgroup.api.history.service;

import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.request.ValidEvaluation;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.validator.EvaluationRequestValidator;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ResourceUpdateService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logs the evaluations that NPD leads report for a collaborator (SCRUM-249, HU-01): the probation one and
 * any additional one after it. Only the Operations administrator logs them; {@code SecurityConfig} refuses
 * the other roles.
 * <p>
 * The system decides the kind: the first evaluation of a person on probation is the probation one, any
 * other is additional. The evaluation's Talent Review result becomes the collaborator's, audited in the
 * planner. The entry and that change are saved in one transaction, so a failure of either leaves nothing
 * saved.
 */
@Service
public class EvaluationService {

	/** The unique index that allows one probation evaluation per collaborator (V20). */
	static final String ONE_PROBATION_INDEX = "history_entry_one_probation";

	private final HistoryEntryLogger logger;

	private final EvaluationRequestValidator validator;

	private final HistoryEntryRepository repository;

	private final CatalogService catalogs;

	private final ResourceUpdateService resources;

	/**
	 * Creates the service.
	 *
	 * @param logger the collaborator checks, the date and the save shared by every logged entry
	 * @param validator the rules of the Talent Review, the rating and the texts
	 * @param repository history entries, to know whether the probation evaluation exists
	 * @param catalogs the Talent Review names of the card returned (planner)
	 * @param resources sets the collaborator's Talent Review result (planner)
	 */
	EvaluationService(HistoryEntryLogger logger, EvaluationRequestValidator validator,
			HistoryEntryRepository repository, CatalogService catalogs, ResourceUpdateService resources) {
		this.logger = logger;
		this.validator = validator;
		this.repository = repository;
		this.catalogs = catalogs;
		this.resources = resources;
	}

	/**
	 * Logs an evaluation in a collaborator's history and makes its Talent Review result the collaborator's.
	 * <p>
	 * The checks go from the collaborator to the form: an unknown collaborator first, then one on Baja, then
	 * the fields. The entry is saved before the collaborator's Talent Review changes.
	 *
	 * @param command the collaborator, the fields of the form and who logs it
	 * @return the saved entry, as the timeline shows it, with its kind, today's date and when it was logged
	 * @throws NotFoundException if the collaborator does not exist
	 * @throws ApiException {@link ErrorCode#COLLABORATOR_TERMINATED} if the collaborator is on Baja, or
	 *         {@link ErrorCode#CONCURRENT_MODIFICATION} if another probation evaluation or another save of
	 *         the collaborator happened at the same moment
	 * @throws ValidationException with every invalid field
	 */
	@Transactional
	public TimelineEntryResponse log(LogEvaluationCommand command) {
		ResourceResponse collaborator = logger.requireLoggable(command.employeeId());
		ValidEvaluation evaluation = validator.validate(command);
		HistoryEntry entry = new HistoryEntry();
		entry.setEmployeeId(evaluation.employeeId());
		entry.setType(HistoryEntryType.EVALUATION);
		entry.setEvaluationKind(kindOf(evaluation.employeeId(), collaborator.onProbation()));
		entry.setTalentReviewId(evaluation.talentReviewId());
		entry.setRating(evaluation.rating());
		entry.setDescription(evaluation.comment());
		entry.setFeedbackSource(evaluation.feedbackSource());
		entry.setCreatedBy(evaluation.actor());
		TimelineEntryResponse saved = save(entry);
		resources.updateTalentReview(evaluation.employeeId(), evaluation.talentReviewId(), evaluation.actor());
		return saved;
	}

	/**
	 * Probation for the first evaluation of a person on probation, additional for any other (SCRUM-249
	 * CA-06).
	 */
	private EvaluationKind kindOf(long employeeId, boolean onProbation) {
		boolean probationDone = repository.existsByEmployeeIdAndTypeAndEvaluationKind(employeeId,
				HistoryEntryType.EVALUATION, EvaluationKind.PROBATION);
		return onProbation && !probationDone ? EvaluationKind.PROBATION : EvaluationKind.ADDITIONAL;
	}

	/**
	 * Saves the entry with the Talent Review names of its card. Another administrator who saved the same
	 * person's probation evaluation meanwhile breaks the unique index: that is a concurrent change, and
	 * retrying logs this one as additional. Any other violation is not expected and goes on unchanged.
	 */
	private TimelineEntryResponse save(HistoryEntry entry) {
		try {
			return logger.save(entry, catalogs.names(Catalog.TALENT_REVIEWS));
		}
		catch (DataIntegrityViolationException ex) {
			String message = ex.getMostSpecificCause().getMessage();
			if (message != null && message.contains(ONE_PROBATION_INDEX)) {
				throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(), Map.of());
			}
			throw ex;
		}
	}

}
