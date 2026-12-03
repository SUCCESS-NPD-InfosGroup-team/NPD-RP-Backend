package com.npdinfosgroup.api.history.persistence.entity;

/**
 * Kind of entry of a collaborator's history, one filter chip of the timeline each (HU-05 CA-01).
 */
public enum HistoryEntryType {

	/** A performance evaluation reported by the client (SCRUM-102). */
	EVALUATION,

	/** A recognition of the collaborator's work (SCRUM-60). */
	RECOGNITION,

	/** An incident that may affect future assignments (SCRUM-61). */
	INCIDENT,

	/** A change of role or level, or the role at hire, logged automatically (SCRUM-62). */
	ROLE_CHANGE

}
