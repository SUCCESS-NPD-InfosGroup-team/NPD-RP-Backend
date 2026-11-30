package com.npdinfosgroup.api.planner.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ProjectRepository;
import com.npdinfosgroup.api.planner.persistence.repository.TerminationReasonRepository;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The rules of a departure registered from the resource detail (HU-09): the version, the termination
 * date and an active reason, every problem at once.
 */
class ResourceRequestValidatorTerminationTest {

	private static final LocalDate HIRE_DATE = LocalDate.of(2024, 3, 1);

	private static final short BAJA = 3;

	private static final short RESIGNATION = 1;

	private static final short ROLE_CHANGE = 9;

	private final CatalogService catalogs = mock();

	private final ResourceRequestValidator validator = new ResourceRequestValidator(
			Validation.buildDefaultValidatorFactory().getValidator(), catalogs, mock(ProjectRepository.class),
			mock(EmployeeRepository.class), Clock.systemUTC(), mock(TerminationReasonRepository.class));

	/** Baja exists, the resignation reason is active and "Cambio de rol" is inactive. */
	@BeforeEach
	void catalogs() {
		when(catalogs.findStatusId("BAJA")).thenReturn(Optional.of(BAJA));
		when(catalogs.findActive(Catalog.TERMINATION_REASONS, RESIGNATION)).thenReturn(Optional.of(true));
		when(catalogs.findActive(Catalog.TERMINATION_REASONS, ROLE_CHANGE)).thenReturn(Optional.of(false));
	}

	/** A valid departure gives the id of the Baja status; the hire date itself is accepted. */
	@Test
	void returnsTheBajaStatus() {
		assertThat(validator.validateTermination(command(2, HIRE_DATE, RESIGNATION), HIRE_DATE)).isEqualTo(BAJA);
		assertThat(validator.validateTermination(command(2, LocalDate.of(2026, 11, 28), RESIGNATION), null))
			.isEqualTo(BAJA);
	}

	/** Without version, date and reason the three fields are reported together, in form order. */
	@Test
	void reportsEveryMissingFieldAtOnce() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateTermination(command(null, null, null), HIRE_DATE))
			.satisfies(ex -> {
				assertThat(ex.getProblems()).extracting(FieldProblem::field)
					.containsExactly("termination.date", "termination.reasonId", "version");
				assertThat(ex.getProblems()).extracting(FieldProblem::code).containsOnly(FieldErrorCode.REQUIRED);
			});
	}

	/** The departure cannot be before the hire date. */
	@Test
	void rejectsADateBeforeTheHireDate() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateTermination(command(2, HIRE_DATE.minusDays(1), RESIGNATION), HIRE_DATE))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("termination.date", FieldErrorCode.DATE_BEFORE_HIRE)));
	}

	/** An unknown reason, and "Cambio de rol", which only a role change gives, are rejected. */
	@Test
	void rejectsUnknownAndInactiveReasons() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateTermination(command(2, HIRE_DATE, (short) 99), HIRE_DATE))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("termination.reasonId", FieldErrorCode.UNKNOWN_ID)));
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateTermination(command(2, HIRE_DATE, ROLE_CHANGE), HIRE_DATE))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("termination.reasonId", FieldErrorCode.NOT_SPECIFIED_VALUE)));
	}

	private static TerminateResourceCommand command(Integer version, LocalDate date, Short reasonId) {
		return new TerminateResourceCommand(7, version, date, reasonId, "mperez");
	}

}
