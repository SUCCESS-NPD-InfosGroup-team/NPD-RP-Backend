package com.npdinfosgroup.api.history.service.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import org.junit.jupiter.api.Test;

/**
 * The text rules shared by the entry forms (SCRUM-251 design decision 3): stripping, required and length, and
 * the optional texts of an evaluation (SCRUM-249).
 */
class EntryTextRulesTest {

	/** Only the spaces at both ends go; {@code null} stays {@code null}. */
	@Test
	void stripsBothEnds() {
		assertThat(EntryTextRules.strip("  Buen  trabajo \n")).isEqualTo("Buen  trabajo");
		assertThat(EntryTextRules.strip(null)).isNull();
	}

	/** Missing and empty are required, over the limit is too long, at the limit there is no problem. */
	@Test
	void checksRequiredAndLength() {
		List<FieldProblem> problems = new ArrayList<>();

		EntryTextRules.checkText("a", null, 3, problems);
		EntryTextRules.checkText("b", "", 3, problems);
		EntryTextRules.checkText("c", "abcd", 3, problems);
		EntryTextRules.checkText("d", "abc", 3, problems);

		assertThat(problems).containsExactly(FieldProblem.of("a", FieldErrorCode.REQUIRED),
				FieldProblem.of("b", FieldErrorCode.REQUIRED), FieldProblem.of("c", FieldErrorCode.TOO_LONG));
	}

	/** An optional text may be missing or empty; only over the limit is a problem. */
	@Test
	void checksOnlyTheLengthOfAnOptionalText() {
		List<FieldProblem> problems = new ArrayList<>();

		EntryTextRules.checkOptionalText("a", null, 3, problems);
		EntryTextRules.checkOptionalText("b", "", 3, problems);
		EntryTextRules.checkOptionalText("c", "abcd", 3, problems);
		EntryTextRules.checkOptionalText("d", "abc", 3, problems);

		assertThat(problems).containsExactly(FieldProblem.of("c", FieldErrorCode.TOO_LONG));
	}

}
