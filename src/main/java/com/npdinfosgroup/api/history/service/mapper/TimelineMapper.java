package com.npdinfosgroup.api.history.service.mapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.history.dto.response.EvaluationDetail;
import com.npdinfosgroup.api.history.dto.response.IncidentDetail;
import com.npdinfosgroup.api.history.dto.response.RoleChangeDetail;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.CurrentRole;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.EvaluationTotals;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.Incidents;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.LastEvaluation;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.ProbationEvaluation;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse.Recognitions;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import org.springframework.stereotype.Component;

/**
 * Turns history entries into the cards of the timeline (the common data and only the detail of the
 * entry's type) and into the side summary.
 */
@Component
public class TimelineMapper {

	/**
	 * Builds the card of one entry.
	 *
	 * @param entry the entry
	 * @param talentReviews names of every Talent Review value by id, inactive ones included, because an old
	 *        evaluation may point to a value deactivated since
	 * @return the entry, with the detail object of its type and the other two {@code null}
	 */
	public TimelineEntryResponse toEntry(HistoryEntry entry, Map<Long, String> talentReviews) {
		return new TimelineEntryResponse(entry.getId(), entry.getType(), entry.getEventDate(), entry.getTitle(),
				entry.getDescription(), entry.getCreatedBy(), entry.getCreatedAt(), evaluation(entry, talentReviews),
				incident(entry), roleChange(entry));
	}

	/**
	 * The Talent Review of an evaluation, with its name.
	 *
	 * @param id id of the value
	 * @param talentReviews names of every value by id
	 * @return the value; its name is {@code null} if the id is unknown, which the foreign key prevents
	 */
	public IdName talentReview(long id, Map<Long, String> talentReviews) {
		return new IdName(id, talentReviews.get(id));
	}

	/**
	 * Builds the side summary from the whole history of a person (CA-08). The history comes newest first,
	 * so the first entry of each kind is the latest one.
	 *
	 * @param history every entry of the person, in timeline order
	 * @param employee the person's record today: role, level and the end of probation
	 * @param talentReviews names of every Talent Review value by id
	 * @return the summary
	 */
	public TimelineSummaryResponse toSummary(List<HistoryEntry> history, ResourceResponse employee,
			Map<Long, String> talentReviews) {
		List<HistoryEntry> evaluations = ofType(history, HistoryEntryType.EVALUATION);
		List<HistoryEntry> recognitions = ofType(history, HistoryEntryType.RECOGNITION);
		List<HistoryEntry> incidents = ofType(history, HistoryEntryType.INCIDENT);
		Optional<HistoryEntry> probation = evaluations.stream()
			.filter(entry -> entry.getEvaluationKind() == EvaluationKind.PROBATION)
			.findFirst();
		long probationCount = evaluations.stream()
			.filter(entry -> entry.getEvaluationKind() == EvaluationKind.PROBATION)
			.count();
		Optional<HistoryEntry> lastIncident = incidents.stream().findFirst();

		return new TimelineSummaryResponse(
				new ProbationEvaluation(probation.isPresent(), employee.probationEndDate(),
						probation.map(HistoryEntry::getEventDate).orElse(null),
						probation.map(entry -> talentReview(entry.getTalentReviewId(), talentReviews)).orElse(null)),
				evaluations.stream()
					.findFirst()
					.map(entry -> new LastEvaluation(entry.getEventDate(), entry.getEvaluationKind(),
							talentReview(entry.getTalentReviewId(), talentReviews), entry.getRating()))
					.orElse(null),
				new EvaluationTotals(evaluations.size(), probationCount, evaluations.size() - probationCount),
				new Recognitions(recognitions.size(),
						recognitions.stream().findFirst().map(HistoryEntry::getEventDate).orElse(null)),
				new Incidents(incidents.size(), lastIncident.map(HistoryEntry::getEventDate).orElse(null),
						lastIncident.map(HistoryEntry::getIncidentSeverity).orElse(null)),
				currentRole(ofType(history, HistoryEntryType.ROLE_CHANGE).stream().findFirst(), employee));
	}

	private CurrentRole currentRole(Optional<HistoryEntry> lastChange, ResourceResponse employee) {
		String role = employee.assignment() == null || employee.assignment().clientRole() == null ? null
				: employee.assignment().clientRole().name();
		return new CurrentRole(role, employee.level(), lastChange.map(HistoryEntry::getEventDate).orElse(null),
				lastChange.map(HistoryEntry::getPreviousRole).orElse(null),
				lastChange.map(HistoryEntry::getPreviousLevel).orElse(null));
	}

	private static List<HistoryEntry> ofType(List<HistoryEntry> history, HistoryEntryType type) {
		return history.stream().filter(entry -> entry.getType() == type).toList();
	}

	private EvaluationDetail evaluation(HistoryEntry entry, Map<Long, String> talentReviews) {
		return switch (entry.getType()) {
			case EVALUATION -> new EvaluationDetail(entry.getEvaluationKind(),
					talentReview(entry.getTalentReviewId(), talentReviews), entry.getRating(), entry.getFeedbackSource());
			case RECOGNITION, INCIDENT, ROLE_CHANGE -> null;
		};
	}

	private IncidentDetail incident(HistoryEntry entry) {
		return switch (entry.getType()) {
			case INCIDENT -> new IncidentDetail(entry.getIncidentType(), entry.getIncidentSeverity());
			case EVALUATION, RECOGNITION, ROLE_CHANGE -> null;
		};
	}

	private RoleChangeDetail roleChange(HistoryEntry entry) {
		return switch (entry.getType()) {
			case ROLE_CHANGE -> new RoleChangeDetail(Boolean.TRUE.equals(entry.getInitialRole()), entry.getPreviousRole(),
					entry.getNewRole(), entry.getPreviousLevel(), entry.getNewLevel(), entry.getClientName(),
					entry.getProjectName());
			case EVALUATION, RECOGNITION, INCIDENT -> null;
		};
	}

}
