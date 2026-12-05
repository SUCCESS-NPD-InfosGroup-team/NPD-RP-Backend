package com.npdinfosgroup.api.history.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.npdinfosgroup.api.history.dto.request.TimelineCriteria;
import com.npdinfosgroup.api.history.dto.response.DateRange;
import com.npdinfosgroup.api.history.dto.response.TimelineCounts;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.query.HistoryEntrySpecifications;
import com.npdinfosgroup.api.history.persistence.query.TypeCount;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import com.npdinfosgroup.api.history.service.mapper.TimelineMapper;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.shared.dto.PageInfo;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a collaborator's history for the timeline screen (HU-05). Writing the entries belongs to the
 * logging stories (SCRUM-102, SCRUM-60, SCRUM-61, SCRUM-62).
 */
@Service
public class TimelineQueryService {

	/** Scope of the field messages of the timeline ({@code validation.timeline.<field>.<CODE>}). */
	static final String MESSAGE_SCOPE = "timeline";

	/** Newest event first; on the same day, last logged first (CA-02). */
	private static final Sort TIMELINE_ORDER = Sort.by(Order.desc("eventDate"), Order.desc("id"));

	private final HistoryEntryRepository repository;

	private final ResourceQueryService resources;

	private final CatalogService catalogs;

	private final TimelineMapper mapper;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param repository history entries
	 * @param resources the collaborator's record (planner), for the 404 and the hire date
	 * @param catalogs the names of the Talent Review values (planner)
	 * @param mapper builds the cards
	 * @param clock business clock, for today
	 */
	TimelineQueryService(HistoryEntryRepository repository, ResourceQueryService resources, CatalogService catalogs,
			TimelineMapper mapper, Clock clock) {
		this.repository = repository;
		this.resources = resources;
		this.catalogs = catalogs;
		this.mapper = mapper;
		this.clock = clock;
	}

	/**
	 * Of some collaborators, the ones whose probation evaluation is already logged, for the probation end
	 * notice (SCRUM-243): those get no more notices. Only an evaluation of kind «periodo de prueba» counts;
	 * an additional one does not. One query for all of them.
	 *
	 * @param employeeIds employee ids; may be empty
	 * @return the ids with a probation evaluation; empty without querying when none is given
	 */
	@Transactional(readOnly = true)
	public Set<Long> withProbationEvaluation(Collection<Long> employeeIds) {
		if (employeeIds.isEmpty()) {
			return Set.of();
		}
		return Set.copyOf(repository.findEmployeesWithEvaluation(employeeIds, HistoryEntryType.EVALUATION,
				EvaluationKind.PROBATION));
	}

	/**
	 * One page of a collaborator's timeline, with the range applied and the count of each type.
	 * <p>
	 * Without {@code from} the range starts on the hire date; without {@code to} it ends today, or on the
	 * hire date if that is later (a hire still to come). The counts use the range but not the type, so
	 * each filter chip shows how many entries it would show (CA-01).
	 *
	 * @param employeeId employee id
	 * @param criteria type and range; {@code null} values take their default
	 * @param pageable page number and size; its sort is ignored, the order is always the timeline's
	 * @return the page, the range and the counts; an empty page with every count at 0 without entries
	 * @throws com.npdinfosgroup.api.shared.exception.NotFoundException if the employee does not exist
	 * @throws ValidationException if {@code to} is before {@code from}
	 */
	@Transactional(readOnly = true)
	public TimelineResponse findTimeline(long employeeId, TimelineCriteria criteria, Pageable pageable) {
		ResourceResponse employee = resources.get(employeeId);
		DateRange range = rangeOf(criteria, employee.hireDate());

		List<Specification<HistoryEntry>> filters = new ArrayList<>();
		filters.add(HistoryEntrySpecifications.ofEmployee(employeeId));
		filters.add(HistoryEntrySpecifications.between(range.from(), range.to()));
		if (criteria.type() != null) {
			filters.add(HistoryEntrySpecifications.ofType(criteria.type()));
		}
		Page<HistoryEntry> page = repository.findAll(Specification.allOf(filters),
				PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), TIMELINE_ORDER));

		Map<Long, String> talentReviews = catalogs.names(Catalog.TALENT_REVIEWS);
		List<TimelineEntryResponse> items = page.getContent()
			.stream()
			.map(entry -> mapper.toEntry(entry, talentReviews))
			.toList();
		return new TimelineResponse(items,
				new PageInfo(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()), range,
				countsOf(repository.countByType(employeeId, range.from(), range.to())));
	}

	/**
	 * The side summary of a collaborator's history (CA-08): probation evaluation, last evaluation, totals
	 * and the current role. It always covers the whole history, whatever the timeline filters are.
	 *
	 * @param employeeId employee id
	 * @return the summary; totals at 0 and {@code null} dates without entries
	 * @throws com.npdinfosgroup.api.shared.exception.NotFoundException if the employee does not exist
	 */
	@Transactional(readOnly = true)
	public TimelineSummaryResponse findSummary(long employeeId) {
		ResourceResponse employee = resources.get(employeeId);
		return mapper.toSummary(repository.findByEmployeeIdOrderByEventDateDescIdDesc(employeeId), employee,
				catalogs.names(Catalog.TALENT_REVIEWS));
	}

	private DateRange rangeOf(TimelineCriteria criteria, LocalDate hireDate) {
		LocalDate from = criteria.from() != null ? criteria.from() : hireDate;
		LocalDate today = LocalDate.now(clock);
		LocalDate to = criteria.to() != null ? criteria.to() : (from.isAfter(today) ? from : today);
		if (to.isBefore(from)) {
			throw new ValidationException(MESSAGE_SCOPE, List.of(FieldProblem.of("to", FieldErrorCode.CONFLICTING_VALUES)));
		}
		return new DateRange(from, to);
	}

	private TimelineCounts countsOf(List<TypeCount> counts) {
		Map<HistoryEntryType, Long> byType = new EnumMap<>(HistoryEntryType.class);
		counts.forEach(count -> byType.put(count.type(), count.total()));
		long all = byType.values().stream().mapToLong(Long::longValue).sum();
		return new TimelineCounts(all, byType.getOrDefault(HistoryEntryType.EVALUATION, 0L),
				byType.getOrDefault(HistoryEntryType.RECOGNITION, 0L), byType.getOrDefault(HistoryEntryType.INCIDENT, 0L),
				byType.getOrDefault(HistoryEntryType.ROLE_CHANGE, 0L));
	}

}
