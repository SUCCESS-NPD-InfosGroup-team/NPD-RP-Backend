package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Arrays;
import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * The settings of the assignment end reminder and the Arribos link ({@code docs/specs/SCRUM-244/design.md}
 * Decision 3): what makes the application refuse to start, and how the values are cleaned.
 */
class AssignmentEndPropertiesTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

	private static final Validator VALIDATOR = FACTORY.getValidator();

	private static final List<String> OPERATIONS = List.of("operaciones.npd@infosgroup.com");

	private static final List<Integer> DAYS = List.of(30, 15, 7);

	@AfterAll
	static void closeFactory() {
		FACTORY.close();
	}

	/** The defaults are valid, and the first reminder is the widest window. */
	@Test
	void acceptsTheDefaults() {
		AssignmentEndProperties properties = new AssignmentEndProperties(List.of(), OPERATIONS, DAYS);

		assertThat(VALIDATOR.validate(properties)).isEmpty();
		assertThat(properties.firstReminderDays()).isEqualTo(30);
	}

	/** Blank addresses are dropped and the others stripped; without the lists they are empty, never null. */
	@Test
	void cleansTheAddresses() {
		AssignmentEndProperties properties = new AssignmentEndProperties(
				Arrays.asList("", " cs@infosgroup.com ", null), null, DAYS);

		assertThat(properties.customerSuccess()).containsExactly("cs@infosgroup.com");
		assertThat(properties.operations()).isEmpty();
	}

	/** Operations is required; a mistyped address stops the startup. */
	@Test
	void requiresValidAddresses() {
		assertThat(VALIDATOR.validate(new AssignmentEndProperties(List.of(), List.of(), DAYS)))
			.extracting(violation -> violation.getPropertyPath().toString())
			.containsExactly("operations");
		assertThat(VALIDATOR.validate(new AssignmentEndProperties(List.of("cs"), OPERATIONS, DAYS))).isNotEmpty();
	}

	/** At least one reminder day is required. */
	@Test
	void requiresReminderDays() {
		AssignmentEndProperties properties = new AssignmentEndProperties(List.of(), OPERATIONS, null);

		assertThat(VALIDATOR.validate(properties)).extracting(violation -> violation.getPropertyPath().toString())
			.containsExactly("reminderDays");
		assertThat(properties.firstReminderDays()).isZero();
	}

	/** The days go from the first reminder to the last, strictly decreasing, and are never negative. */
	@Test
	void rejectsReminderDaysOutOfOrder() {
		assertThatIllegalArgumentException().isThrownBy(() -> new AssignmentEndProperties(List.of(), OPERATIONS,
				List.of(7, 15, 30)))
			.withMessageContaining("reminder-days");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new AssignmentEndProperties(List.of(), OPERATIONS, List.of(30, 30)));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new AssignmentEndProperties(List.of(), OPERATIONS, List.of(30, -1)));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new AssignmentEndProperties(List.of(), OPERATIONS, Arrays.asList(30, null)));
	}

	/** The Arribos link, absent without a frontend URL. */
	@Test
	void buildsTheArrivalsLink() {
		assertThat(new NoticeLinkProperties("https://npd.example.com/").arrivalsUrl())
			.contains("https://npd.example.com/arribos-proximos");
		assertThat(new NoticeLinkProperties("").arrivalsUrl()).isEmpty();
	}

}
