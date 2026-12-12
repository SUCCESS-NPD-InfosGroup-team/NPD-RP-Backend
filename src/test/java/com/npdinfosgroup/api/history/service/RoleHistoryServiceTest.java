package com.npdinfosgroup.api.history.service;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.initialRole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import com.npdinfosgroup.api.history.dto.RoleSnapshot;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntry;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.persistence.repository.HistoryEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The automatic role-change entries (HU-04): what counts as a change, what the entry says and the
 * initial role.
 */
class RoleHistoryServiceTest {

	private static final long EMPLOYEE = 321;

	private static final String ACTOR = "operations-administrator.user";

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

	private static final RoleSnapshot JUNIOR = new RoleSnapshot("Junior Developer", (short) 1, "Banesco", "Core");

	private final HistoryEntryRepository repository = mock();

	private RoleHistoryService service;

	/** A fixed clock at noon in Bogotá; the person's latest role entry is not set unless a test does. */
	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(Instant.parse("2026-12-04T17:00:00Z"), ZoneId.of("America/Bogota"));
		service = new RoleHistoryService(repository, clock);
		givenLastRole(null);
	}

	/** A new role at the client: the entry says who, where, from what and to what. */
	@Test
	void writesAnEntryWhenTheRoleChanges() {
		HistoryEntry last = initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1);
		last.setNewRole("Junior Developer");
		givenLastRole(last);

		boolean written = service.recordRoleChange(EMPLOYEE, JUNIOR,
				new RoleSnapshot("Developer", (short) 1, "Banesco", "Core"), ACTOR);

		HistoryEntry saved = saved();
		assertThat(written).isTrue();
		assertThat(saved.getType()).isEqualTo(HistoryEntryType.ROLE_CHANGE);
		assertThat(saved.getInitialRole()).isFalse();
		assertThat(saved.getPreviousRole()).isEqualTo("Junior Developer");
		assertThat(saved.getNewRole()).isEqualTo("Developer");
		assertThat(saved.getPreviousLevel()).isEqualTo((short) 1);
		assertThat(saved.getNewLevel()).isEqualTo((short) 1);
		assertThat(saved.getClientName()).isEqualTo("Banesco");
		assertThat(saved.getProjectName()).isEqualTo("Core");
		assertThat(saved.getEventDate()).isEqualTo(TODAY);
		assertThat(saved.getCreatedBy()).isEqualTo(ACTOR);
	}

	/** A level 1 to 2 with the same role is a role change too (CA-06). */
	@Test
	void writesAnEntryWhenOnlyTheLevelChanges() {
		givenLastRole(initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1));

		boolean written = service.recordRoleChange(EMPLOYEE, roleOf("QA Funcional", 1), roleOf("QA Funcional", 2), ACTOR);

		assertThat(written).isTrue();
		assertThat(saved().getPreviousLevel()).isEqualTo((short) 1);
		assertThat(saved().getNewLevel()).isEqualTo((short) 2);
	}

	/** Another field of the record, or another project with the same role and level: no entry (CA-03). */
	@Test
	void writesNothingWhenRoleAndLevelAreTheSame() {
		givenLastRole(initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1));

		boolean written = service.recordRoleChange(EMPLOYEE, roleOf("QA Funcional", 1),
				new RoleSnapshot("QA Funcional", (short) 1, "Otro cliente", "Otro proyecto"), ACTOR);

		assertThat(written).isFalse();
		verify(repository, never()).saveAndFlush(any());
	}

	/** Leaving the project empties the role but changes nothing held, so nothing is written. */
	@Test
	void writesNothingWhenTheRoleBecomesEmpty() {
		givenLastRole(initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1));

		boolean written = service.recordRoleChange(EMPLOYEE, roleOf("QA Funcional", 1),
				new RoleSnapshot(null, (short) 1, null, null), ACTOR);

		assertThat(written).isFalse();
	}

	/** A new level with no project keeps the role held and leaves the client and project empty. */
	@Test
	void keepsTheHeldRoleWhenTheLevelChangesWithoutProject() {
		givenLastRole(initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1));

		service.recordRoleChange(EMPLOYEE, roleOf("QA Funcional", 1), new RoleSnapshot(null, (short) 2, null, null), ACTOR);

		HistoryEntry saved = saved();
		assertThat(saved.getPreviousRole()).isEqualTo("QA Funcional");
		assertThat(saved.getNewRole()).isEqualTo("QA Funcional");
		assertThat(saved.getNewLevel()).isEqualTo((short) 2);
		assertThat(saved.getClientName()).isNull();
		assertThat(saved.getProjectName()).isNull();
	}

	/** Coming back to the role held before leaving the project is not a change. */
	@Test
	void writesNothingWhenTheSameRoleReturns() {
		givenLastRole(initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1));

		boolean written = service.recordRoleChange(EMPLOYEE, new RoleSnapshot(null, (short) 1, null, null),
				roleOf("QA Funcional", 1), ACTOR);

		assertThat(written).isFalse();
	}

	/** Without an earlier role entry, the previous values are the record before the save. */
	@Test
	void usesTheRecordBeforeWhenThereIsNoEntry() {
		service.recordRoleChange(EMPLOYEE, JUNIOR, new RoleSnapshot("Developer", (short) 1, "Banesco", "Core"), ACTOR);

		assertThat(saved().getPreviousRole()).isEqualTo("Junior Developer");
		assertThat(saved().getPreviousLevel()).isEqualTo((short) 1);
	}

	/** The role at hire: no previous values, dated on the hire date, with the client and project as text. */
	@Test
	void writesTheInitialRole() {
		service.recordInitialRole(EMPLOYEE, LocalDate.of(2026, 11, 2), JUNIOR, ACTOR);

		HistoryEntry saved = saved();
		assertThat(saved.getInitialRole()).isTrue();
		assertThat(saved.getEventDate()).isEqualTo(LocalDate.of(2026, 11, 2));
		assertThat(saved.getPreviousRole()).isNull();
		assertThat(saved.getNewRole()).isEqualTo("Junior Developer");
		assertThat(saved.getNewLevel()).isEqualTo((short) 1);
		assertThat(saved.getClientName()).isEqualTo("Banesco");
		assertThat(saved.getCreatedBy()).isEqualTo(ACTOR);
	}

	/** A person registered without project still gets the initial entry, with an empty role. */
	@Test
	void writesTheInitialRoleWithoutProject() {
		service.recordInitialRole(EMPLOYEE, LocalDate.of(2026, 11, 2), new RoleSnapshot(null, (short) 2, null, null), ACTOR);

		assertThat(saved().getNewRole()).isNull();
		assertThat(saved().getNewLevel()).isEqualTo((short) 2);
	}

	/** A corrected hire date moves the initial entry; the same date, or no initial entry, changes nothing. */
	@Test
	void movesTheInitialRoleWithTheHireDate() {
		HistoryEntry initial = initialRole(EMPLOYEE, LocalDate.of(2024, 1, 8), 1);
		when(repository.findFirstByEmployeeIdAndInitialRoleTrue(EMPLOYEE)).thenReturn(Optional.of(initial));

		service.moveInitialRole(EMPLOYEE, LocalDate.of(2024, 1, 15));
		assertThat(initial.getEventDate()).isEqualTo(LocalDate.of(2024, 1, 15));
		verify(repository).saveAndFlush(initial);

		service.moveInitialRole(EMPLOYEE, LocalDate.of(2024, 1, 15));
		when(repository.findFirstByEmployeeIdAndInitialRoleTrue(EMPLOYEE)).thenReturn(Optional.empty());
		service.moveInitialRole(EMPLOYEE, LocalDate.of(2025, 1, 1));
		verify(repository).saveAndFlush(any());
	}

	private static RoleSnapshot roleOf(String role, int level) {
		return new RoleSnapshot(role, (short) level, "Cliente", "Proyecto");
	}

	private void givenLastRole(HistoryEntry last) {
		when(repository.findFirstByEmployeeIdAndTypeOrderByIdDesc(EMPLOYEE, HistoryEntryType.ROLE_CHANGE))
			.thenReturn(Optional.ofNullable(last));
	}

	private HistoryEntry saved() {
		ArgumentCaptor<HistoryEntry> captor = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(repository).saveAndFlush(captor.capture());
		return captor.getValue();
	}

}
