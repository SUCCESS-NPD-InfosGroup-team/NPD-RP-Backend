package com.npdinfosgroup.api.history.dto.request;

import java.math.BigDecimal;

public record LogEvaluationCommand(long employeeId, Short talentReviewId, BigDecimal rating, String comment,
		String feedbackSource, String actor) {
}
