package com.npdinfosgroup.api.reports.persistence.entity;

/**
 * Stored outcome of a monthly report. A month without a row is not generated yet, so that status is never
 * stored (SCRUM-265 design, Data model).
 */
public enum MonthlyReportStatus {

	/** The report, its collaborators and its movements are saved. */
	GENERATED,

	/** The last attempt failed; the hourly tick retries it. */
	FAILED

}
