package com.npdinfosgroup.api.reports.persistence.entity;

/**
 * Why a movement happened, shown in the «Motivo» column of the monthly report.
 */
public enum MovementReason {

	/** A hire: in this report and not in the previous one. */
	NEW_IN_REPORT,

	/** Taken out of the project, without leaving the company. */
	REMOVED_FROM_PROJECT,

	/**
	 * The project was deactivated. Kept for the contract: a project with a team cannot be deactivated, so it
	 * is never produced (SCRUM-265 design, Decision 1).
	 */
	PROJECT_DEACTIVATED,

	/** Estado changed to Baja. */
	TERMINATED

}
