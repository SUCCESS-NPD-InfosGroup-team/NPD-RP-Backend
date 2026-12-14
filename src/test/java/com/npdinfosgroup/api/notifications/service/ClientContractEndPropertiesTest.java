package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * The settings of the client contract end notice and the frontend link
 * ({@code docs/specs/SCRUM-194/design.md} Decision 3): what makes the application refuse to start. The
 * recipients are not a setting (SCRUM-313).
 */
class ClientContractEndPropertiesTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

	private static final Validator VALIDATOR = FACTORY.getValidator();

	@AfterAll
	static void closeFactory() {
		FACTORY.close();
	}

	/** The defaults are valid. */
	@Test
	void acceptsTheDefaults() {
		assertThat(VALIDATOR.validate(new ClientContractEndProperties(30, 15))).isEmpty();
	}

	/** The first notice needs at least one day, and the second cannot be negative. */
	@Test
	void requiresValidThresholds() {
		assertThat(VALIDATOR.validate(new ClientContractEndProperties(0, -1)))
			.extracting(violation -> violation.getPropertyPath().toString())
			.containsExactlyInAnyOrder("firstNoticeDays", "secondNoticeDays");
	}

	/** The reminder must come after the first notice, closer to the end date. */
	@Test
	void rejectsASecondNoticeNotBeforeTheFirst() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ClientContractEndProperties(15, 15))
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
