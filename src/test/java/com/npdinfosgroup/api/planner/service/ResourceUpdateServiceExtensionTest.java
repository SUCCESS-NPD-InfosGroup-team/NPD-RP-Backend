package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.history.service.RoleHistoryService;
import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateCommand;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The extension of an expired end date from the resource detail (HU-12): the checks that stop it, in
 * their order, and the only field it writes.
 */
class ResourceUpdateServiceExtensionTest {

	private static final LocalDate EXPIRED = LocalDate.of(2026, 11, 25);

	private static final LocalDate NEW_END = LocalDate.of(2027, 3, 31);

	private final ResourceRequestValidator validator = mock();

	private final EmployeeRepository employees = mock();

	private final AuditService audit = mock();

	private final RoleHistoryService roleHistory = mock();

	private final ResourceMapper mapper = mock();

	private final ResourceQueryService queries = mock();

	private final ResourceUpdateService service = new ResourceUpdateService(validator, employees, queries, audit,
			mapper, roleHistory);

	private final ExtendEndDateCommand command = new ExtendEndDateCommand(7, 2, NEW_END, false, "mperez");

	private Employee employee;

	/** An Activo resource on a project whose end date passed, stored with the version that was read. */
	@BeforeEach
	void pendingResource() {
		employee = new Employee();
		employee.setId(7L);
		employee.setVersion(2);
		employee.setProjectId(12L);
		employee.setLeaderId(755L);
		employee.setProjectEndDate(EXPIRED);
		withStatus("ACTIVO");
		when(employees.findDetailedById(7L)).thenReturn(Optional.of(employee));
		withSituation("PENDIENTE_CONFIRMACION");
	}

	/** Only the end date changes, the change is audited with the actor and the record comes back. */
	@Test
	void savesTheNewEndDate() {
		ResourceResponse response = mock();
		when(audit.recordChanges(eq("employee"), eq(7L), any(), any(), eq("mperez"))).thenReturn(1);
		when(mapper.toResponse(eq(employee), any(), eq("mperez"), anyLong())).thenReturn(response);

		assertThat(service.extendEndDate(command)).isSameAs(response);

		assertThat(employee.getProjectEndDate()).isEqualTo(NEW_END);
		assertThat(employee.getProjectId()).isEqualTo(12L);
		assertThat(employee.getLeaderId()).isEqualTo(755L);
		verify(validator).validateExtension(command);
		verify(employees).flush();
		verify(employees).refresh(employee);
		verify(roleHistory).recordRoleChange(eq(7L), any(), any(), eq("mperez"));
	}

	/** "Indefinido" is saved as no end date. */
	@Test
	void savesIndefiniteAsNoEndDate() {
		service.extendEndDate(new ExtendEndDateCommand(7, 2, null, true, "mperez"));

		assertThat(employee.getProjectEndDate()).isNull();
		verify(employees).flush();
	}

	/** A resource that does not exist is a 404. */
	@Test
	void rejectsAnUnknownResource() {
		when(employees.findDetailedById(7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.extendEndDate(command)).isInstanceOf(NotFoundException.class);
	}

	/** A stale version is reported before the situation: someone else may have extended it already. */
	@Test
	void reportsAStaleVersionFirst() {
		employee.setVersion(3);
		withSituation("ASIGNADO");

		assertThatThrownBy(() -> service.extendEndDate(command)).isInstanceOf(ApiException.class)
			.extracting(ex -> ((ApiException) ex).getCode())
			.isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
		verify(validator, never()).validateExtension(any());
	}

	/**
	 * A resource that is not Pendiente de confirmación is a conflict, and nothing is validated or
	 * written.
	 *
	 * @param situation situation of the resource in {@code resource_v}
	 */
	@ParameterizedTest
	@ValueSource(strings = { "ASIGNADO", "SIN_PROYECTO" })
	void rejectsAResourceThatIsNotPending(String situation) {
		withSituation(situation);

		assertNotPending();
	}

	/** A resource on Baja is rejected even if the view calls it pending (an imported record). */
	@Test
	void rejectsAResourceOnBaja() {
		withStatus("BAJA");

		assertNotPending();
	}

	/** An invalid date changes nothing and leaves no audit. */
	@Test
	void writesNothingWhenTheDateIsInvalid() {
		doThrow(new ValidationException("resource", List.of(FieldProblem.of("endDate", FieldErrorCode.DATE_IN_PAST))))
			.when(validator)
			.validateExtension(command);

		assertThatThrownBy(() -> service.extendEndDate(command)).isInstanceOf(ValidationException.class);
		assertThat(employee.getProjectEndDate()).isEqualTo(EXPIRED);
		verify(employees, never()).flush();
		verify(audit, never()).recordChanges(any(), anyLong(), any(), any(), any());
	}

	private void assertNotPending() {
		assertThatThrownBy(() -> service.extendEndDate(command)).isInstanceOf(ApiException.class)
			.extracting(ex -> ((ApiException) ex).getCode())
			.isEqualTo(ErrorCode.NOT_PENDING_CONFIRMATION);
		verify(validator, never()).validateExtension(any());
		verify(employees, never()).flush();
		assertThat(employee.getProjectEndDate()).isEqualTo(EXPIRED);
	}

	/** Sets the read-only status relation, as Hibernate does when it loads the employee. */
	private void withStatus(String code) {
		ResourceStatus status = mock();
		when(status.getCode()).thenReturn(code);
		ReflectionTestUtils.setField(employee, "status", status);
	}

	/** The situation {@code resource_v} gives the resource. */
	private void withSituation(String code) {
		when(queries.isPendingConfirmation(7L)).thenReturn("PENDIENTE_CONFIRMACION".equals(code));
	}

}
