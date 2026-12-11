package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import com.npdinfosgroup.api.history.dto.response.ProjectExit;
import com.npdinfosgroup.api.history.service.AuditQueryService;
import com.npdinfosgroup.api.planner.dto.response.ClientResponse;
import com.npdinfosgroup.api.planner.dto.response.ItemsResponse;
import com.npdinfosgroup.api.planner.dto.response.RosterPerson;
import com.npdinfosgroup.api.planner.service.ClientQueryService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import org.junit.jupiter.api.Test;

/**
 * The departures of a month without a database (SCRUM-265 design, Decision 1): September in Bogota, a Baja
 * with its reason, a removal, and the NPD lead and the «No especificado» exit left out.
 */
class MonthlyDepartureFinderTest {

	private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);

	private final AuditQueryService audit = mock();

	private final ResourceQueryService resources = mock();

	private final ClientQueryService clients = mock();

	private final MonthlyDepartureFinder finder = new MonthlyDepartureFinder(audit, resources, clients,
			Clock.fixed(Instant.parse("2026-10-01T11:00:00Z"), ZoneId.of("America/Bogota")));

	/** The exits of the month are departures, dated in Bogota; the lead and the inactive client are not. */
	@Test
	void findsTheDeparturesOfTheMonth() {
		Instant removed = Instant.parse("2026-09-11T15:00:00Z");
		Instant lastNight = Instant.parse("2026-10-01T04:30:00Z");
		when(audit.projectExits(Instant.parse("2026-09-01T05:00:00Z"), Instant.parse("2026-10-01T05:00:00Z")))
			.thenReturn(List.of(new ProjectExit(5, removed, "TIGO", "Tigo", "Abdiel Pinzón", null),
					new ProjectExit(6, lastNight, "BANCO", "Mercantil", "Abdiel Pinzón", "Renuncia voluntaria"),
					new ProjectExit(7, removed, "TIGO", "Tigo", null, null),
					new ProjectExit(8, removed, "No especificado", "No especificado", null, null),
					new ProjectExit(9, removed, "TIGO", "Tigo", null, null)));
		when(clients.list(false)).thenReturn(new ItemsResponse<>(List.of(new ClientResponse(1, "No especificado", false))));
		when(resources.findPeople(anyCollection())).thenReturn(List.of(person(5, false), person(6, false),
				person(7, true), person(8, false)));

		List<MonthlyReportMovement> rows = finder.find(SEPTEMBER);

		assertThat(rows).extracting(MonthlyReportMovement::getEmployeeId).containsExactly(5L, 6L);
		assertThat(rows.getFirst()).satisfies(row -> {
			assertThat(row.getType()).isEqualTo(MovementType.DEPARTURE);
			assertThat(row.getReason()).isEqualTo(MovementReason.REMOVED_FROM_PROJECT);
			assertThat(row.getMovementDate()).isEqualTo(LocalDate.of(2026, 9, 11));
			assertThat(row.getEmployeeNumber()).isEqualTo("5");
			assertThat(row.getClientName()).isEqualTo("TIGO");
			assertThat(row.getProjectName()).isEqualTo("Tigo");
			assertThat(row.getNpdLeadName()).isEqualTo("Abdiel Pinzón");
		});
		assertThat(rows.getLast()).satisfies(row -> {
			assertThat(row.getReason()).isEqualTo(MovementReason.TERMINATED);
			assertThat(row.getTerminationReason()).isEqualTo("Renuncia voluntaria");
			assertThat(row.getMovementDate()).isEqualTo(LocalDate.of(2026, 9, 30));
		});
	}

	/** A month without exits asks nothing else. */
	@Test
	void findsNothingWithoutExits() {
		when(audit.projectExits(any(), any())).thenReturn(List.of());

		assertThat(finder.find(SEPTEMBER)).isEmpty();
		verify(resources, never()).findPeople(any());
	}

	private static RosterPerson person(long id, boolean npdLead) {
		return new RosterPerson(id, String.valueOf(id), "Persona " + id, null, null, null, null, npdLead);
	}

}
