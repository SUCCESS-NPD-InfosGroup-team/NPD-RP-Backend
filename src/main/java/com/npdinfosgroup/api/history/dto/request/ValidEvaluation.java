package com.npdinfosgroup.api.history.dto.request;

public record ValidEvaluation(long employeeId, short talentReviewId, short rating, String comment,
		String feedbackSource, String actor) {
}
