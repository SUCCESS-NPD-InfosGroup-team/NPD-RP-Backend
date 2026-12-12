package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.history.service.RoleHistoryService;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.persistence.entity.Employee;
import com.npdinfosgroup.api.planner.persistence.entity.ResourceStatus;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.service.mapper.ResourceMapper;
import com.npdinfosgroup.api.planner.service.validator.ResourceRequestValidator;
import com.npdinfosgroup.api.shared.exception.ApiException;
import com.npdinfosgroup.api.shared.exception.ErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The departure registered from the resource detail (HU-09): the checks that stop it, in their order,
 * and the record it writes.
 */
class ResourceUpdateServiceTerminationTest {

	private static final short BAJA = 3;

	private static final LocalDate HIRE_DATE = LocalDate.of(2024, 3, 1);

	private static final LocalDate TERMINATION_DATE = LocalDate.of(2026, 11, 28);

	private final ResourceRequestValidator validator = mock();

	private final EmployeeRepository employees = mock();

	private final AuditService audit = mock();

	private final RoleHistoryService roleHistory = mock();

	private final ResourceMapper mapper = mock();

	private final ResourceQueryService queries = mock();

	private final ResourceUpdateService service = new ResourceUpdateService(validator, employees, queries, audit,
			mapper, roleHistory);

	private final TerminateResourceCommand command = new TerminateResourceCommand(7, 2, TERMINATION_DATE,
			(short) 1, "mperez");

	private Employee employee;

	/** An Activo resource on a project, stored with the version that was read; the departure is valid. */
	@BeforeEach
	void storedResource() {
		employee = new Employee();
		employee.setId(7L);
		employee.setVersion(2);
		employee.setStatusId((short) 1);
		employee.setHireDate(HIRE_DATE);
		employee.setProjectId(12L);
		employee.setLeaderId(755L);
		employee.setClientRoleId(8L);
		employee.setEquipmentProviderId((short) 1);
		employee.setClientContactEmail("contacto@caja.com");
		employee.setProjectEndDate(LocalDate.of(2026, 12, 31));
		withStatus("ACTIVO");
		when(employees.findDetailedById(7L)).thenReturn(Optional.of(employee));
		when(validator.validateTermination(command, HIRE_DATE)).thenReturn(BAJA);
	}

	/** The resource goes on Baja with its termination, leaves its project and the change is audited. */
	@Test
	void putsTheResourceOnBajaAndOutOfItsProject() {
		ResourceResponse response = mock();
		when(audit.recordChanges(eq("employee"), eq(7L), any(), any(), eq("mperez"))).thenReturn(9);
		when(mapper.toResponse(eq(employee), any(), eq("mperez"), anyLong())).thenReturn(response);

		assertThat(service.terminate(command)).isSameAs(response);

		assertThat(employee.getStatusId()).isEqualTo(BAJA);
		assertThat(employee.getTerminationDate()).isEqualTo(TERMINATION_DATE);
		assertThat(employee.getTerminationReasonId()).isEqualTo((short) 1);
		assertThat(employee.getProjectId()).isNull();
		assertThat(employee.getLeaderId()).isNull();
		assertThat(employee.getClientRoleId()).isNull();
		assertThat(employee.getEquipmentProviderId()).isNull();
		assertThat(employee.getClientContactEmail()).isNull();
		assertThat(employee.getProjectEndDate()).isNull();
		verify(employees).flush();
		verify(employees).refresh(employee);
		verify(roleHistory).recordRoleChange(eq(7L), any(), any(), eq("mperez"));
	}

	/** A resource that does not exist is a 404. */
	@Test
	void rejectsAnUnknownResource() {
		when(employees.findDetailedById(7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.terminate(command)).isInstanceOf(NotFoundException.class);
	}

	/** A stale version is reported before the Baja check: someone else may have put it on Baja. */
	@Test
	void reportsAStaleVersionFirst() {
		employee.setVersion(3);
		withStatus("BAJA");

		assertThatThrownBy(() -> service.terminate(command)).isInstanceOf(ApiException.class)
			.extracting(ex -> ((ApiException) ex).getCode())
			.isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
		verify(validator, never()).validateTermination(any(), any());
	}

	/** A resource already on Baja is a conflict, and nothing is validated or written. */
	@Test
	void rejectsAResourceAlreadyOnBaja() {
		withStatus("BAJA");

		assertThatThrownBy(() -> service.terminate(command)).isInstanceOf(ApiException.class)
			.extracting(ex -> ((ApiException) ex).getCode())
			.isEqualTo(ErrorCode.RESOURCE_TERMINATED);
		verify(validator, never()).validateTermination(any(), any());
		verify(employees, never()).flush();
	}

	/** An invalid departure changes nothing and leaves no audit. */
	@Test
	void writesNothingWhenTheDepartureIsInvalid() {
		when(validator.validateTermination(command, HIRE_DATE)).thenThrow(new ValidationException("resource",
				List.of(FieldProblem.of("termination.date", FieldErrorCode.DATE_BEFORE_HIRE))));

		assertThatThrownBy(() -> service.terminate(command)).isInstanceOf(ValidationException.class);
		assertThat(employee.getProjectId()).isEqualTo(12L);
		verify(employees, never()).flush();
		verify(audit, never()).recordChanges(any(), anyLong(), any(), any(), any());
	}

	/** Sets the read-only status relation, as Hibernate does when it loads the employee. */
	private void withStatus(String code) {
		ResourceStatus status = mock();
		when(status.getCode()).thenReturn(code);
		ReflectionTestUtils.setField(employee, "status", status);
	}

}
