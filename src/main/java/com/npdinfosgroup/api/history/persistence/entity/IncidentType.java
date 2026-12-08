package com.npdinfosgroup.api.history.persistence.entity;

/**
 * What an incident is about (SCRUM-251). A fixed list, so incidents can be compared in the summary and the
 * reports; {@link #OTHER} covers the rest, explained in the description of the incident.
 */
public enum IncidentType {

	/** Asistencia. */
	ATTENDANCE,

	/** Conducta. */
	CONDUCT,

	/** Calidad del trabajo. */
	WORK_QUALITY,

	/** Otro: the description says what it is. */
	OTHER

}
