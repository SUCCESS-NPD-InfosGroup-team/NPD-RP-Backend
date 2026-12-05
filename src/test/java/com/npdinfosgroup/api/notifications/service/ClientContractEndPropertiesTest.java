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
 * The settings of the client contract end notice and the frontend link
 * ({@code docs/specs/SCRUM-194/design.md} Decision 3): what makes the application refuse to start, and how
 * the values are cleaned.
 */
class ClientContractEndPropertiesTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

	private static final Validator VALIDATOR = FACTORY.getValidator();

	private static final List<String> OPERATIONS = List.of("operaciones.npd@infosgroup.com");

	@AfterAll
	static void closeFactory() {
		FACTORY.close();
	}

	/** The defaults are valid. */
	@Test
	void acceptsTheDefaults() {
		assertThat(VALIDATOR.validate(new ClientContractEndProperties(List.of(), OPERATIONS, 30, 15))).isEmpty();
	}

	/** An empty variable gives a blank address: it is dropped, and the others are stripped. */
	@Test
	void dropsBlankAddresses() {
		ClientContractEndProperties properties = new ClientContractEndProperties(Arrays.asList("", " ventas@infosgroup.com ", null),
				OPERATIONS, 30, 15);

		assertThat(properties.sales()).containsExactly("ventas@infosgroup.com");
	}

	/** Without settings the lists are empty, never null. */
	@Test
	void treatsMissingListsAsEmpty() {
		ClientContractEndProperties properties = new ClientContractEndProperties(null, null, 30, 15);

		assertThat(properties.sales()).isEmpty();
		assertThat(properties.operations()).isEmpty();
	}

	/** Operations is always needed: it is in copy, or the only recipient. */
	@Test
	void requiresOperations() {
		assertThat(VALIDATOR.validate(new ClientContractEndProperties(List.of(), List.of(), 30, 15)))
			.extracting(violation -> violation.getPropertyPath().toString())
			.containsExactly("operations");
	}

	/** A mistyped address stops the startup instead of failing at the first send. */
	@Test
	void rejectsAnInvalidAddress() {
		assertThat(VALIDATOR.validate(new ClientContractEndProperties(List.of("ventas"), OPERATIONS, 30, 15)))
			.isNotEmpty();
	}

	/** The reminder must come after the first notice, closer to the end date. */
	@Test
	void rejectsASecondNoticeNotBeforeTheFirst() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ClientContractEndProperties(List.of(), OPERATIONS, 15, 15))
			.withMessageContaining("second-notice-days");
	}

	/** The project link drops the trailing slash and is absent without a frontend URL. */
	@Test
	void buildsTheProjectLink() {
		assertThat(new NoticeLinkProperties(" https://npd.example.com/ ").projectUrl(7))
			.contains("https://npd.example.com/proyectos/7");
		assertThat(new NoticeLinkProperties(null).projectUrl(7)).isEmpty();
		assertThat(new NoticeLinkProperties("").projectUrl(7)).isEmpty();
	}

	/** The link goes into an href: only web links. */
	@Test
	void rejectsAFrontendUrlThatIsNotAWebLink() {
		assertThatIllegalArgumentException().isThrownBy(() -> new NoticeLinkProperties("javascript:alert(1)"));
	}

}
