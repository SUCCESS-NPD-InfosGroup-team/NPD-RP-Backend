package com.npdinfosgroup.api.history.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import org.springframework.stereotype.Component;

/**
 * The steps every entry logged by the Operations administrator shares (recognitions, incidents and
 * evaluations; SCRUM-251 design decision 3): the collaborator must exist and not be on Baja, and the entry is dated on the day it
 * is logged (business time) and saved at once.
 * <p>
 * It opens no transaction of its own: it runs inside the {@code @Transactional} method of the service that
 * logs the entry, so a failure leaves nothing saved.
 */
@Component
class HistoryEntryLogger {

	private final HistoryEntryRepository repository;

	private final ResourceQueryService resources;

	private final TimelineMapper mapper;

	private final Clock clock;

	/**
	 * Creates the logger.
	 *
	 * @param repository history entries
	 * @param resources the collaborator's record (planner), for the 404 and the Baja check
	 * @param mapper builds the card returned, the same the timeline returns
	 * @param clock business clock, for the day of the entry
	 */
	HistoryEntryLogger(HistoryEntryRepository repository, ResourceQueryService resources, TimelineMapper mapper,
			Clock clock) {
		this.repository = repository;
		this.resources = resources;
		this.mapper = mapper;
		this.clock = clock;
	}

	/**
	 * Checks that a collaborator can receive new entries: it exists and is not on Baja today. A person who
	 * returned from Baja can receive them again.
	 *
	 * @param employeeId the collaborator
	 * @return the collaborator's record, for a caller that needs more of it (an evaluation reads whether the
	 *         person is on probation)
	 * @throws NotFoundException if the collaborator does not exist
	 * @throws ApiException {@link ErrorCode#COLLABORATOR_TERMINATED} if the collaborator is on Baja
	 */
	ResourceResponse requireLoggable(long employeeId) {
		ResourceResponse resource = resources.get(employeeId);
		if (ResourceRequestValidator.TERMINATED.equals(resource.status().code())) {
			throw new ApiException(ErrorCode.COLLABORATOR_TERMINATED, List.of(), Map.of());
		}
		return resource;
	}

	/**
	 * Dates an entry today and saves it, flushing at once so a database failure surfaces in the request.
	 *
	 * @param entry the entry, complete except for its date
	 * @return the saved entry, as the timeline shows it, with when it was logged
	 */
	TimelineEntryResponse save(HistoryEntry entry) {
		return save(entry, Map.of());
	}

	/**
	 * Dates an entry today and saves it, like {@link #save(HistoryEntry)}, and names its Talent Review in the
	 * card returned: an evaluation needs it, the other entries have none.
	 *
	 * @param entry the entry, complete except for its date
	 * @param talentReviews the name of each Talent Review by id
	 * @return the saved entry, as the timeline shows it, with when it was logged
	 */
	TimelineEntryResponse save(HistoryEntry entry, Map<Long, String> talentReviews) {
		entry.setEventDate(LocalDate.now(clock));
		return mapper.toEntry(repository.saveAndFlush(entry), talentReviews);
	}

}
