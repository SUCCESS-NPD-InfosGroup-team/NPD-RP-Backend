package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.planner.dto.response.ClientHeadcountResponse;
import com.npdinfosgroup.api.planner.persistence.query.ClientHeadcount;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceSituationRepository;
import com.npdinfosgroup.api.planner.persistence.repository.RosterEntryRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The counts of the Tablero (SCRUM-256), without a database: Baja is the status left out, and each row
 * of the counts per client keeps its order and values.
 */
class ResourceQueryServiceTest {

	private EmployeeRepository employees;

	private RosterEntryRepository roster;

	private ResourceQueryService service;

	/** The service with mocked employees and roster. */
	@BeforeEach
	void createService() {
		employees = mock(EmployeeRepository.class);
		roster = mock(RosterEntryRepository.class);
		service = new ResourceQueryService(employees, mock(ResourceSituationRepository.class),
				roster, mock(AuditService.class), mock(ResourceMapper.class));
	}

	/** Each client keeps its id, name, internal flag, count and order. */
	@Test
	void mapsEveryClientInOrder() {
		when(roster.countByClient("BAJA")).thenReturn(List.of(new ClientHeadcount(4L, "BLADEX", false, 24),
				new ClientHeadcount(1L, "NPD-ADMINISTRACION", true, 9)));

		assertThat(service.clientHeadcounts()).containsExactly(new ClientHeadcountResponse(4, "BLADEX", false, 24),
				new ClientHeadcountResponse(1, "NPD-ADMINISTRACION", true, 9));
	}

	/** CA-05: without collaborators, an empty list and not an error. */
	@Test
	void returnsAnEmptyListWithoutCollaborators() {
		when(roster.countByClient("BAJA")).thenReturn(List.of());

		assertThat(service.clientHeadcounts()).isEmpty();
	}

	/** «Recursos activos» and «Rol no especificado» count everyone but Baja. */
	@Test
	void countsTheCurrentCollaboratorsWithoutBaja() {
		when(employees.countByStatus_CodeNot("BAJA")).thenReturn(161L);
		when(employees.countByClientRoleIdIsNullAndStatus_CodeNot("BAJA")).thenReturn(46L);

		assertThat(service.countCurrent()).isEqualTo(161);
		assertThat(service.countCurrentWithoutClientRole()).isEqualTo(46);
	}

}
