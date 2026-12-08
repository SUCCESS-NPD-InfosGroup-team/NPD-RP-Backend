package com.npdinfosgroup.api.history;

import java.time.LocalDate;

import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;

/**
 * Complete history entries of each type, not saved, as the logging stories will write them. Role changes
 * keep the role "QA Funcional" on "CAJA DE AHORROS · Caja de Ahorros".
 */
public final class HistoryEntryFixture {

	public static final String AUTHOR = "operations-administrator.user";

	public static final String ROLE = "QA Funcional";

	private HistoryEntryFixture() {
	}

	public static HistoryEntry evaluation(long employeeId, LocalDate date, EvaluationKind kind, short talentReviewId,
			int rating) {
		HistoryEntry entry = entry(employeeId, HistoryEntryType.EVALUATION, date);
		entry.setEvaluationKind(kind);
		entry.setTalentReviewId(talentReviewId);
		entry.setRating((short) rating);
		entry.setFeedbackSource("Gerencia de QA · Caja de Ahorros");
		entry.setDescription("Buen dominio funcional.");
		return entry;
	}

	public static HistoryEntry recognition(long employeeId, LocalDate date) {
		HistoryEntry entry = entry(employeeId, HistoryEntryType.RECOGNITION, date);
		entry.setTitle("Reconocimiento interno NPD");
		entry.setDescription("Apoyó la inducción de dos QA nuevos.");
		return entry;
	}

	public static HistoryEntry incident(long employeeId, LocalDate date, IncidentSeverity severity) {
		HistoryEntry entry = entry(employeeId, HistoryEntryType.INCIDENT, date);
		entry.setTitle("Ausencia sin aviso");
		entry.setIncidentType(IncidentType.ATTENDANCE);
		entry.setIncidentSeverity(severity);
		entry.setDescription("Se acordó avisar al líder ante cualquier ausencia.");
		return entry;
	}

	public static HistoryEntry roleChange(long employeeId, LocalDate date, int previousLevel, int newLevel) {
		HistoryEntry entry = initialRole(employeeId, date, newLevel);
		entry.setInitialRole(false);
		entry.setPreviousRole(ROLE);
		entry.setPreviousLevel((short) previousLevel);
		return entry;
	}

	public static HistoryEntry initialRole(long employeeId, LocalDate date, int level) {
		HistoryEntry entry = entry(employeeId, HistoryEntryType.ROLE_CHANGE, date);
		entry.setInitialRole(true);
		entry.setNewRole(ROLE);
		entry.setNewLevel((short) level);
		entry.setClientName("CAJA DE AHORROS");
		entry.setProjectName("Caja de Ahorros");
		return entry;
	}

	/** The entry as if saved with that id, for the tests that do not use the database. */
	public static HistoryEntry withId(long id, HistoryEntry entry) {
		entry.setId(id);
		return entry;
	}

	private static HistoryEntry entry(long employeeId, HistoryEntryType type, LocalDate date) {
		HistoryEntry entry = new HistoryEntry();
		entry.setEmployeeId(employeeId);
		entry.setType(type);
		entry.setEventDate(date);
		entry.setCreatedBy(AUTHOR);
		return entry;
	}

}
