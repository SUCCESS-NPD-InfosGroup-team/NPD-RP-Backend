package com.npdinfosgroup.api.history.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.npdinfosgroup.api.history.dto.AuditChange;
import com.npdinfosgroup.api.history.persistence.entity.AuditEntry;
import com.npdinfosgroup.api.history.persistence.repository.AuditEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records who changed what and when, for the modules that edit data.
 * <p>
 * Writes join the caller's transaction, so a change and its audit rows are saved together or not at
 * all.
 */
@Service
public class AuditService {

	private static final String CREATE = "CREATE";

	private static final String UPDATE = "UPDATE";

	private static final String DELETE = "DELETE";

	private static final String DOWNLOAD = "DOWNLOAD";

	private final AuditEntryRepository repository;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param repository audit rows
	 * @param clock gives the moment of each change
	 */
	AuditService(AuditEntryRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	/**
	 * Records the creation of a record: one row per field with a value, with no previous value.
	 *
	 * @param entityType audited table, for example {@code employee}
	 * @param entityId id of the new record
	 * @param initialValues values as the user sees them, by field name; {@code null} values are skipped
	 * @param actor username of who created it
	 */
	@Transactional
	public void recordCreation(String entityType, long entityId, Map<String, String> initialValues, String actor) {
		Instant now = clock.instant();
		List<AuditEntry> entries = initialValues.entrySet()
			.stream()
			.filter(value -> Objects.nonNull(value.getValue()))
			.map(value -> entry(entityType, entityId, CREATE, value.getKey(), null, value.getValue(), actor, now))
			.toList();
		repository.saveAll(entries);
	}

	/**
	 * Records an edit: one row per field whose value changed, with the previous and the new value.
	 * Fields that kept their value are not recorded, so an edit that changed nothing leaves no rows.
	 *
	 * @param entityType audited table, for example {@code employee}
	 * @param entityId id of the edited record
	 * @param before values before the edit, as the user sees them, by field name; a missing field or
	 *        a {@code null} value means the field was empty
	 * @param after values after the edit, in the same form
	 * @param actor username of who edited it
	 * @return how many fields changed
	 */
	@Transactional
	public int recordChanges(String entityType, long entityId, Map<String, String> before, Map<String, String> after,
			String actor) {
		Instant now = clock.instant();
		// Fields of both snapshots, in their order: a field can appear only after the edit (a new project)
		// or only before it (a project left on Baja)
		Set<String> fields = new LinkedHashSet<>(before.keySet());
		fields.addAll(after.keySet());
		List<AuditEntry> entries = fields.stream()
			.filter(field -> !Objects.equals(before.get(field), after.get(field)))
			.map(field -> entry(entityType, entityId, UPDATE, field, before.get(field), after.get(field), actor, now))
			.toList();
		repository.saveAll(entries);
		return entries.size();
	}

	/**
	 * Records the deletion of a record: one row per field with a value, with its last value and no new
	 * value, so what the record was stays in the log after it is gone.
	 *
	 * @param entityType audited table, for example {@code app_user}
	 * @param entityId id of the deleted record
	 * @param lastValues values as the user saw them, by field name; {@code null} values are skipped
	 * @param actor username of who deleted it, or {@code system}
	 */
	@Transactional
	public void recordDeletion(String entityType, long entityId, Map<String, String> lastValues, String actor) {
		Instant now = clock.instant();
		List<AuditEntry> entries = lastValues.entrySet()
			.stream()
			.filter(value -> Objects.nonNull(value.getValue()))
			.map(value -> entry(entityType, entityId, DELETE, value.getKey(), value.getValue(), null, actor, now))
			.toList();
		repository.saveAll(entries);
	}

	/**
	 * Records a download of a record, such as a monthly report: one row per detail, with no previous value,
	 * so who downloaded what, when and how stays in the log.
	 *
	 * @param entityType audited table, for example {@code monthly_report}
	 * @param entityId id of the downloaded record
	 * @param details what was downloaded, by name, for example the period and the format; {@code null} values
	 *        are skipped
	 * @param actor username of who downloaded it
	 */
	@Transactional
	public void recordDownload(String entityType, long entityId, Map<String, String> details, String actor) {
		Instant now = clock.instant();
		List<AuditEntry> entries = details.entrySet()
			.stream()
			.filter(value -> Objects.nonNull(value.getValue()))
			.map(value -> entry(entityType, entityId, DOWNLOAD, value.getKey(), null, value.getValue(), actor, now))
			.toList();
		repository.saveAll(entries);
	}

	/**
	 * Who changed a record last.
	 *
	 * @param entityType audited table
	 * @param entityId id of the record
	 * @return the username, or empty if the record was never changed through the API (for example,
	 *         it came from the planner import)
	 */
	@Transactional(readOnly = true)
	public Optional<String> findLastActor(String entityType, long entityId) {
		return repository.findFirstByEntityTypeAndEntityIdOrderByOccurredAtDescIdDesc(entityType, entityId)
			.map(AuditEntry::getActor);
	}

	/**
	 * The last change of a record: who made it, when, and which fields it touched. Every field saved in
	 * one creation or edit shares its moment, so they are read together.
	 *
	 * @param entityType audited table
	 * @param entityId id of the record
	 * @return the change, or empty if the record was never changed through the API (for example, it came
	 *         from the planner import)
	 */
	@Transactional(readOnly = true)
	public Optional<AuditChange> findLastChange(String entityType, long entityId) {
		return repository.findFirstByEntityTypeAndEntityIdOrderByOccurredAtDescIdDesc(entityType, entityId)
			.map(last -> new AuditChange(last.getActor(), last.getOccurredAt(), last.getAction(),
					repository.findByEntityTypeAndEntityIdAndOccurredAtOrderByIdAsc(entityType, entityId,
							last.getOccurredAt())
						.stream()
						.map(AuditEntry::getField)
						.toList()));
	}

	private static AuditEntry entry(String entityType, long entityId, String action, String field, String oldValue,
			String newValue, String actor, Instant occurredAt) {
		AuditEntry entry = new AuditEntry();
		entry.setEntityType(entityType);
		entry.setEntityId(entityId);
		entry.setAction(action);
		entry.setField(field);
		entry.setOldValue(oldValue);
		entry.setNewValue(newValue);
		entry.setActor(actor);
		entry.setOccurredAt(occurredAt);
		return entry;
	}

}
