package com.npdinfosgroup.api.history.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

import com.npdinfosgroup.api.history.dto.RoleSnapshot;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the automatic "Cambio de rol" entries of a collaborator's history (HU-04), for the operations
 * that save a person's role or level.
 * <p>
 * Writes join the caller's transaction and are flushed at once, so a role change and its entry are saved
 * together or not at all: an entry that cannot be written makes the whole operation fail (CA-05).
 */
@Service
public class RoleHistoryService {

	private final HistoryEntryRepository repository;

	private final Clock clock;

	/**
	 * Creates the service.
	 *
	 * @param repository history entries
	 * @param clock business clock, for the day of a change
	 */
	RoleHistoryService(HistoryEntryRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	/**
	 * Writes the "Rol inicial" of a person just registered: their first role and level, with no previous
	 * values, dated on the hire date.
	 *
	 * @param employeeId id of the new employee
	 * @param hireDate hire date, the day of the entry
	 * @param role the first role and level, with the client and project as text; the role may be empty
	 * @param actor username of who registered the person
	 */
	@Transactional
	public void recordInitialRole(long employeeId, LocalDate hireDate, RoleSnapshot role, String actor) {
		HistoryEntry entry = entry(employeeId, hireDate, role, actor);
		entry.setInitialRole(true);
		entry.setNewRole(role.role());
		entry.setNewLevel(role.level());
		repository.saveAndFlush(entry);
	}

	/**
	 * Writes a role change if the save changed the person's role or level.
	 * <p>
	 * The role and level held are those of the latest role entry of the person (or, if they have none,
	 * the ones in {@code before}). An empty role after the save (no project) does not change the role
	 * held. Nothing is written when the new role and level equal the held ones.
	 *
	 * @param employeeId employee id
	 * @param before the person's role and level before the save
	 * @param after the person's role and level after the save, with the client and project they are on
	 * @param actor username of who saved the change
	 * @return whether an entry was written
	 */
	@Transactional
	public boolean recordRoleChange(long employeeId, RoleSnapshot before, RoleSnapshot after, String actor) {
		HistoryEntry last = repository.findFirstByEmployeeIdAndTypeOrderByIdDesc(employeeId, HistoryEntryType.ROLE_CHANGE)
			.orElse(null);
		String heldRole = last == null ? before.role() : last.getNewRole();
		Short heldLevel = last == null ? before.level() : last.getNewLevel();
		String newRole = after.role() != null ? after.role() : heldRole;
		if (Objects.equals(newRole, heldRole) && Objects.equals(after.level(), heldLevel)) {
			return false;
		}
		HistoryEntry entry = entry(employeeId, LocalDate.now(clock), after, actor);
		entry.setInitialRole(false);
		entry.setPreviousRole(heldRole);
		entry.setPreviousLevel(heldLevel);
		entry.setNewRole(newRole);
		entry.setNewLevel(after.level());
		repository.saveAndFlush(entry);
		return true;
	}

	/**
	 * Moves the "Rol inicial" of a person to a corrected hire date. It is the only change an entry ever
	 * gets, and it is the system's, not a user's.
	 *
	 * @param employeeId employee id
	 * @param hireDate the new hire date
	 */
	@Transactional
	public void moveInitialRole(long employeeId, LocalDate hireDate) {
		repository.findFirstByEmployeeIdAndInitialRoleTrue(employeeId)
			.filter(entry -> !entry.getEventDate().equals(hireDate))
			.ifPresent(entry -> {
				entry.setEventDate(hireDate);
				repository.saveAndFlush(entry);
			});
	}

	private static HistoryEntry entry(long employeeId, LocalDate date, RoleSnapshot role, String actor) {
		HistoryEntry entry = new HistoryEntry();
		entry.setEmployeeId(employeeId);
		entry.setType(HistoryEntryType.ROLE_CHANGE);
		entry.setEventDate(date);
		entry.setClientName(role.client());
		entry.setProjectName(role.project());
		entry.setCreatedBy(actor);
		return entry;
	}

}
