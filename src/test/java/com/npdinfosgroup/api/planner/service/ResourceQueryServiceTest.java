package com.npdinfosgroup.api.planner.service;

import static com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter.NONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import java.util.List;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import com.npdinfosgroup.api.planner.dto.response.CategoryHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.dto.response.RoleHeadcountResponse;
import com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import com.npdinfosgroup.api.planner.persistence.query.RoleHeadcount;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.GenderRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceSituationRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceStatusRepository;
import com.npdinfosgroup.api.planner.persistence.repository.RosterEntryRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;

/**
 * The counts of the Tablero (SCRUM-256, SCRUM-258, SCRUM-110), without a database: Baja is the status left
 * out, each row keeps its order and values, the four situations are always returned in their order, and
 * the genders always end with «No especificado».
 */
class ResourceQueryServiceTest {

	private EmployeeRepository employees;

	private RosterEntryRepository roster;

	private ResourceStatusRepository statuses;

	private GenderRepository genders;

	private MessageSource messages;

	private ResourceQueryService service;

	/** The service with mocked employees and roster. */
	@BeforeEach
	void createService() {
		employees = mock(EmployeeRepository.class);
		roster = mock(RosterEntryRepository.class);
		statuses = mock(ResourceStatusRepository.class);
		genders = mock(GenderRepository.class);
		messages = mock(MessageSource.class);
		service = new ResourceQueryService(employees, mock(ResourceSituationRepository.class), roster, statuses,
				genders, mock(AuditService.class), mock(ResourceMapper.class), messages);
	}

	/** Each client keeps its id, name, internal flag, count and order. */
	@Test
	void mapsEveryClientInOrder() {
		when(roster.countByClient("BAJA", null, null, null, false)).thenReturn(List.of(new ClientHeadcount(4L, "BLADEX", false, 24),
				new ClientHeadcount(1L, "NPD-ADMINISTRACION", true, 9)));

		assertThat(service.clientHeadcounts(NONE)).containsExactly(new ClientHeadcountResponse(4, "BLADEX", false, 24),
				new ClientHeadcountResponse(1, "NPD-ADMINISTRACION", true, 9));
	}

	/** CA-05: without collaborators, an empty list and not an error. */
	@Test
	void returnsAnEmptyListWithoutCollaborators() {
		when(roster.countByClient("BAJA", null, null, null, false)).thenReturn(List.of());

		assertThat(service.clientHeadcounts(NONE)).isEmpty();
	}

	/** «Recursos activos» and «Rol no especificado» count everyone but Baja. */
	@Test
	void countsTheCurrentCollaboratorsWithoutBaja() {
		when(roster.countCurrent("BAJA", null, null, null, false)).thenReturn(161L);
		when(roster.countCurrent("BAJA", null, null, null, true)).thenReturn(46L);

		assertThat(service.countCurrent(NONE)).isEqualTo(161);
		assertThat(service.countCurrentWithoutClientRole(NONE)).isEqualTo(46);
	}

	/** SCRUM-262: the filter reaches the counts; «Rol no especificado» keeps the client and the status. */
	@Test
	void passesTheFilterToTheCounts() {
		ResourceCountFilter filter = new ResourceCountFilter(4L, "LICENCIA", null, false);
		when(roster.countCurrent("BAJA", 4L, "LICENCIA", null, false)).thenReturn(7L);
		when(roster.countCurrent("BAJA", 4L, "LICENCIA", null, true)).thenReturn(2L);
		when(roster.countByClientRole("BAJA", 4L, "LICENCIA", null, false))
			.thenReturn(List.of(new RoleHeadcount(3L, "QA Funcional", 5)));

		assertThat(service.countCurrent(filter)).isEqualTo(7);
		assertThat(service.countCurrentWithoutClientRole(filter)).isEqualTo(2);
		assertThat(service.roleHeadcounts(filter)).containsExactly(new RoleHeadcountResponse(3, "QA Funcional", 5));
	}

	/** Each status keeps its code, catalog name, count and order. */
	@Test
	void mapsEveryStatusInOrder() {
		when(statuses.headcounts(null, null, null, false)).thenReturn(List.of(new CodeHeadcount("ACTIVO", "Activo", 160),
				new CodeHeadcount("LICENCIA", "Licencia", 1), new CodeHeadcount("BAJA", "Baja", 0)));

		assertThat(service.statusHeadcounts(NONE)).containsExactly(new CategoryHeadcountResponse("ACTIVO", "Activo", 160),
				new CategoryHeadcountResponse("LICENCIA", "Licencia", 1), new CategoryHeadcountResponse("BAJA", "Baja", 0));
	}

	/** CA-06: the four situations in their order, with their labels and 0 for the ones nobody has. */
	@Test
	void returnsTheFourSituationsInOrder() {
		when(roster.countBySituation("BAJA", null, null, null, false)).thenReturn(List.of(new CodeHeadcount("SIN_PROYECTO", "SIN_PROYECTO", 2),
				new CodeHeadcount("ASIGNADO", "ASIGNADO", 151)));
		when(messages.getMessage(eq("resource.situation.ASIGNADO"), isNull(), any(), any())).thenReturn("Asignado");
		when(messages.getMessage(eq("resource.situation.PENDIENTE_CONFIRMACION"), isNull(), any(), any()))
			.thenReturn("Pendiente de confirmación");
		when(messages.getMessage(eq("resource.situation.SIN_PROYECTO"), isNull(), any(), any())).thenReturn("Sin proyecto");
		when(messages.getMessage(eq("resource.situation.LIDER_NPD"), isNull(), any(), any())).thenReturn("Líder NPD");

		assertThat(service.situationHeadcounts(NONE)).containsExactly(new CategoryHeadcountResponse("ASIGNADO", "Asignado", 151),
				new CategoryHeadcountResponse("PENDIENTE_CONFIRMACION", "Pendiente de confirmación", 0),
				new CategoryHeadcountResponse("SIN_PROYECTO", "Sin proyecto", 2),
				new CategoryHeadcountResponse("LIDER_NPD", "Líder NPD", 0));
	}

	/** Each role keeps its id, name, count and order; without roles, an empty list. */
	@Test
	void mapsEveryRoleInOrder() {
		when(roster.countByClientRole("BAJA", null, null, null, false)).thenReturn(List.of(new RoleHeadcount(3L, "QA Funcional", 72),
				new RoleHeadcount(5L, "QA Automatizador", 20)));

		assertThat(service.roleHeadcounts(NONE)).containsExactly(new RoleHeadcountResponse(3, "QA Funcional", 72),
				new RoleHeadcountResponse(5, "QA Automatizador", 20));

		when(roster.countByClientRole("BAJA", null, null, null, false)).thenReturn(List.of());
		assertThat(service.roleHeadcounts(NONE)).isEmpty();
	}

	/**
	 * SCRUM-110: each active gender keeps its code, catalog name, count and order, and «No especificado»
	 * closes the list with its label and the people without an active gender (CA-02); with nobody there,
	 * it is still returned with 0.
	 */
	@Test
	void returnsTheGendersThenNotSpecified() {
		when(genders.activeHeadcounts("BAJA", null, null, null, false)).thenReturn(List.of(new CodeHeadcount("F", "Femenino", 70),
				new CodeHeadcount("M", "Masculino", 88)));
		when(employees.countWithoutActiveGender("BAJA", null, null, null, false)).thenReturn(3L);
		when(messages.getMessage(eq("resource.gender.NO_ESPECIFICADO"), isNull(), any(), any()))
			.thenReturn("No especificado");

		assertThat(service.genderHeadcounts(NONE)).containsExactly(new CategoryHeadcountResponse("F", "Femenino", 70),
				new CategoryHeadcountResponse("M", "Masculino", 88),
				new CategoryHeadcountResponse("NO_ESPECIFICADO", "No especificado", 3));

		when(employees.countWithoutActiveGender("BAJA", null, null, null, false)).thenReturn(0L);
		assertThat(service.genderHeadcounts(NONE)).last()
			.isEqualTo(new CategoryHeadcountResponse("NO_ESPECIFICADO", "No especificado", 0));
	}

}
