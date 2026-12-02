package com.npdinfosgroup.api.access.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.npdinfosgroup.api.access.client.IdentityProviderUnavailableException;
import com.npdinfosgroup.api.access.client.KeycloakAdminClient;
import com.npdinfosgroup.api.access.dto.request.UpdateUserCommand;
import com.npdinfosgroup.api.access.dto.request.UpdateUserRequest;
import com.npdinfosgroup.api.access.dto.response.UserResponse;
import com.npdinfosgroup.api.access.persistence.entity.AppUser;
import com.npdinfosgroup.api.access.persistence.entity.AppUserState;
import com.npdinfosgroup.api.access.persistence.repository.AppUserRepository;
import com.npdinfosgroup.api.access.service.validator.CreateUserRequestValidator;
import com.npdinfosgroup.api.access.service.validator.UpdateUserRequestValidator;
import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.service.NpdLeadEmployeeService;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import com.npdinfosgroup.api.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Edits the full name and the role of a user (SCRUM-53): Keycloak first, then the {@code app_user} row
 * and its audit in one transaction. See {@code docs/specs/SCRUM-53/design.md} §1, §3 and §5.
 * <p>
 * Keycloak and the database cannot share a transaction, so no transaction stays open while waiting for
 * Keycloak, and if anything fails after Keycloak was changed, the old name and role are put back there.
 * A role change closes the user's sessions, so the new role applies from their next request (CA-01).
 * <p>
 * NPD leads do not use the platform (SCRUM-242, decision T-21): nobody can be changed to the NPD lead
 * role. An NPD lead user created before keeps working: renamed with their employee record, through
 * {@link NpdLeadEmployeeService} in the same transaction, or changed to another role, which unlinks the
 * record and leaves it as it is.
 */
@Service
public class UserEditService {

	private static final Logger log = LoggerFactory.getLogger(UserEditService.class);

	/** Entity name of the users in {@code audit_log}, as their creation records it. */
	private static final String AUDIT_ENTITY = "app_user";

	private static final String ADMINISTRATOR = Role.OPERATIONS_ADMINISTRATOR.realmName();

	private static final String NPD_LEADER = Role.NPD_LEADER.realmName();

	private final UpdateUserRequestValidator validator;

	private final AppUserRepository users;

	private final KeycloakAdminClient keycloak;

	private final AuditService audit;

	private final TransactionOperations transactions;

	private final UserQueryService queries;

	private final NpdLeadEmployeeService npdLeads;

	/**
	 * Creates the service.
	 *
	 * @param validator checks the request
	 * @param users reads, locks and saves the user
	 * @param keycloak renames the account, replaces its role and closes its sessions
	 * @param audit records the changed fields
	 * @param transactions runs the save and the audit in one transaction
	 * @param queries builds the response
	 * @param npdLeads renames the employee record of an NPD lead user
	 */
	UserEditService(UpdateUserRequestValidator validator, AppUserRepository users, KeycloakAdminClient keycloak,
			AuditService audit, TransactionOperations transactions, UserQueryService queries,
			NpdLeadEmployeeService npdLeads) {
		this.validator = validator;
		this.users = users;
		this.keycloak = keycloak;
		this.audit = audit;
		this.transactions = transactions;
		this.queries = queries;
		this.npdLeads = npdLeads;
	}

	/**
	 * Changes the full name and the role of a user. Saving the values it already has changes nothing: no
	 * call to Keycloak, no audit, same version (CA-05).
	 *
	 * @param command the user id, its new values with the version that was read, and who edits it
	 * @return the user as it is saved
	 * @throws NotFoundException if the user does not exist
	 * @throws ValidationException with every invalid field; nothing changes
	 * @throws ApiException {@link ErrorCode#CONCURRENT_MODIFICATION} if someone saved the user after the
	 *         version that was read, or {@link ErrorCode#LAST_OPERATIONS_ADMINISTRATOR} if no active
	 *         Operations administrator would remain (CA-04); nothing changes
	 * @throws IdentityProviderUnavailableException if Keycloak cannot be reached; nothing is left changed
	 */
	public UserResponse update(UpdateUserCommand command) {
		long id = command.id();
		UpdateUserRequest request = command.user();
		AppUser user = users.findById(id).orElseThrow(() -> new NotFoundException(id));
		// A stale form is reported before its fields: they may be wrong only because the user changed
		if (request.version() != null && !request.version().equals(user.getVersion())) {
			throw concurrentModification(user);
		}
		validate(request, user);
		Role role = Role.ofRealmName(request.role()).orElseThrow();
		String fullName = request.fullName().strip();
		boolean renames = !fullName.equals(user.getFullName());
		boolean changesRole = !role.realmName().equals(user.getRole());
		if (!renames && !changesRole) {
			return queries.toResponse(user);
		}
		boolean demotesAdministrator = changesRole && ADMINISTRATOR.equals(user.getRole());
		if (demotesAdministrator && user.getState() == AppUserState.ACTIVE
				&& users.countByRoleAndStateAndIdNot(ADMINISTRATOR, AppUserState.ACTIVE, id) == 0) {
			throw lastAdministrator();
		}
		Edit edit = new Edit(user.getKeycloakId(), user.getFullName(), user.getRole());
		try {
			if (renames) {
				keycloak.rename(edit.keycloakId, fullName);
				edit.renamed = true;
			}
			if (changesRole) {
				// Marked before the call: the old role may be gone even if adding the new one fails
				edit.roleTouched = true;
				keycloak.replaceRealmRole(edit.keycloakId, role);
				keycloak.logout(edit.keycloakId);
			}
			UserResponse response = transactions
				.execute(status -> save(new Change(id, request.version(), fullName, role, demotesAdministrator,
						command.actor())));
			log.info("User {} updated", id);
			return response;
		}
		catch (RuntimeException ex) {
			undo(edit);
			throw ex;
		}
	}

	/**
	 * Every invalid field of the request together. Nobody becomes an NPD lead user (SCRUM-242 CA-U1): the
	 * change to {@code npd-leader} is refused as when creating a user, while an NPD lead user created
	 * before can keep the role.
	 */
	private void validate(UpdateUserRequest request, AppUser user) {
		List<FieldProblem> problems = new ArrayList<>();
		try {
			validator.validate(request);
		}
		catch (ValidationException ex) {
			problems.addAll(ex.getProblems());
		}
		if (NPD_LEADER.equals(request.role()) && !NPD_LEADER.equals(user.getRole())) {
			problems.add(FieldProblem.of("role", FieldErrorCode.ROLE_NOT_ASSIGNABLE));
		}
		if (!problems.isEmpty()) {
			throw new ValidationException(CreateUserRequestValidator.MESSAGE_SCOPE, problems);
		}
	}

	/**
	 * Saves the new values with the user locked, rechecking what may have changed while Keycloak was
	 * called: the version and, when an administrator is demoted, that another active one remains. The
	 * administrators are locked before the user, always in the same order, so two administrators who
	 * demote each other at the same time wait for one another and the second one is rejected. The
	 * employee record changes in the same transaction: both are saved, or neither.
	 */
	private UserResponse save(Change change) {
		long id = change.id();
		List<AppUser> administrators = change.demotesAdministrator()
				? users.lockByRoleAndState(ADMINISTRATOR, AppUserState.ACTIVE) : List.of();
		AppUser user = users.lockById(id).orElseThrow(() -> new NotFoundException(id));
		if (!Objects.equals(change.version(), user.getVersion())) {
			throw concurrentModification(user);
		}
		if (administrators.stream().anyMatch(administrator -> administrator.getId() == id)
				&& administrators.size() == 1) {
			throw lastAdministrator();
		}
		Map<String, String> before = auditValues(user);
		changeEmployee(user, change);
		user.setFullName(change.fullName());
		user.setRole(change.role().realmName());
		try {
			users.saveAndFlush(user);
		}
		catch (OptimisticLockingFailureException ex) {
			throw concurrentModification(user);
		}
		audit.recordChanges(AUDIT_ENTITY, id, before, auditValues(user), change.actor());
		return queries.toResponse(user);
	}

	/**
	 * The employee record of an NPD lead user (SCRUM-242 CA-U2, CA-U3): leaving the role unlinks it and
	 * leaves it as it is (status and NPD lead mark), so the collaborators keep their lead; keeping the role
	 * gives it the new name (HU-11 CA-04).
	 */
	private void changeEmployee(AppUser user, Change change) {
		Long employeeId = user.getEmployeeId();
		if (employeeId == null) {
			return;
		}
		if (change.role() != Role.NPD_LEADER) {
			user.setEmployeeId(null);
		}
		else if (!change.fullName().equals(user.getFullName())) {
			npdLeads.rename(employeeId, change.fullName(), change.actor());
		}
	}

	/**
	 * Puts the old name and role back in Keycloak after a failed edit, best effort: if it fails, the
	 * account is logged to fix it by hand. Closed sessions are not undone; the user just logs in again.
	 */
	private void undo(Edit edit) {
		if (edit.roleTouched) {
			undoStep(edit, "role", () -> keycloak.replaceRealmRole(edit.keycloakId, Role.ofRealmName(edit.role).orElseThrow()));
		}
		if (edit.renamed) {
			undoStep(edit, "name", () -> keycloak.rename(edit.keycloakId, edit.fullName));
		}
	}

	/** One step of the undo; a failed one does not stop the next. */
	private static void undoStep(Edit edit, String what, Runnable step) {
		try {
			step.run();
		}
		catch (RuntimeException ex) {
			log.error("Could not put the old {} back in Keycloak account {}: {}", what, edit.keycloakId,
					ex.getClass().getName());
		}
	}

	private static Map<String, String> auditValues(AppUser user) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("fullName", user.getFullName());
		values.put("role", user.getRole());
		if (user.getEmployeeId() != null) {
			values.put("employeeId", user.getEmployeeId().toString());
		}
		return values;
	}

	private static ApiException concurrentModification(AppUser current) {
		return new ApiException(ErrorCode.CONCURRENT_MODIFICATION, List.of(),
				Map.of("currentVersion", current.getVersion()));
	}

	private static ApiException lastAdministrator() {
		return new ApiException(ErrorCode.LAST_OPERATIONS_ADMINISTRATOR, List.of(), Map.of());
	}

	/** What the transaction saves. */
	private record Change(long id, Integer version, String fullName, Role role, boolean demotesAdministrator,
			String actor) {
	}

	/** What was there before the edit and what Keycloak already changed, to undo it. */
	private static final class Edit {

		final UUID keycloakId;

		final String fullName;

		final String role;

		boolean renamed;

		boolean roleTouched;

		Edit(UUID keycloakId, String fullName, String role) {
			this.keycloakId = keycloakId;
			this.fullName = fullName;
			this.role = role;
		}

	}

}
