package com.npdinfosgroup.api.history.service.mapper;

import java.util.Map;

import com.npdinfosgroup.api.history.dto.response.EvaluationDetail;
import com.npdinfosgroup.api.history.dto.response.IncidentDetail;
import com.npdinfosgroup.api.history.dto.response.RoleChangeDetail;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import org.springframework.stereotype.Component;

/**
 * Turns history entries into the cards of the timeline: the common data and only the detail of the
 * entry's type.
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
