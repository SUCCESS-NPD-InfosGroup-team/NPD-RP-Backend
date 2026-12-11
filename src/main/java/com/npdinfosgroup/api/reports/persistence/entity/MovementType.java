package com.npdinfosgroup.api.reports.persistence.entity;

/**
 * Kind of a row of the monthly movements table.
 */
public enum MovementType {

	/** A collaborator who was not in the previous report (Alta). */
	HIRE,

	/** A collaborator who became Sin proyecto during the month (Baja). */
	DEPARTURE

}
