package com.npdinfosgroup.api.planner.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateCommand;
import com.npdinfosgroup.api.planner.persistence.repository.EmployeeRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ProjectRepository;
import com.npdinfosgroup.api.planner.persistence.repository.TerminationReasonRepository;
import com.npdinfosgroup.api.planner.service.CatalogService;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

/**
 * The rules of the new end date of a resource Pendiente de confirmación (HU-12): the version, and a date
 * not before today or "Indefinido", one of the two. Today is fixed so the limit can be tested.
 */
class ResourceRequestValidatorExtensionTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

	private final ResourceRequestValidator validator = new ResourceRequestValidator(
			Validation.buildDefaultValidatorFactory().getValidator(), mock(CatalogService.class),
			mock(ProjectRepository.class), mock(EmployeeRepository.class),
			Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
			mock(TerminationReasonRepository.class));

	/** Today, a later date and "Indefinido" are accepted. */
	@Test
	void acceptsTodayALaterDateAndIndefinite() {
		assertThatCode(() -> validator.validateExtension(command(2, TODAY, false))).doesNotThrowAnyException();
		assertThatCode(() -> validator.validateExtension(command(2, TODAY.plusMonths(3), false)))
			.doesNotThrowAnyException();
		assertThatCode(() -> validator.validateExtension(command(2, null, true))).doesNotThrowAnyException();
	}

	/** Without version, date or "Indefinido" both fields are reported together, in form order. */
	@Test
	void reportsEveryMissingFieldAtOnce() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateExtension(command(null, null, false)))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("endDate", FieldErrorCode.REQUIRED), FieldProblem.of("version", FieldErrorCode.REQUIRED)));
	}

	/** A date and "Indefinido" together contradict each other. */
	@Test
	void rejectsADateWithIndefinite() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateExtension(command(2, TODAY.plusDays(1), true)))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("endDate", FieldErrorCode.CONFLICTING_VALUES)));
	}

	/** Yesterday has already passed: the person would still be Pendiente de confirmación. */
	@Test
	void rejectsADateInThePast() {
		assertThatExceptionOfType(ValidationException.class)
			.isThrownBy(() -> validator.validateExtension(command(2, TODAY.minusDays(1), false)))
			.satisfies(ex -> assertThat(ex.getProblems()).containsExactly(
					FieldProblem.of("endDate", FieldErrorCode.DATE_IN_PAST)));
	}

	private static ExtendEndDateCommand command(Integer version, LocalDate endDate, boolean indefinite) {
		return new ExtendEndDateCommand(7, version, endDate, indefinite, "mperez");
	}

}
