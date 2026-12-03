package com.npdinfosgroup.api.history.persistence.entity;

/**
 * Why an evaluation was made: the mandatory one at the end of probation or a later, optional one.
 */
public enum EvaluationKind {

	/** The mandatory evaluation at 3 months, at the end of probation. */
	PROBATION,

	/** Any optional evaluation after probation. */
	ADDITIONAL

}
