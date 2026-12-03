package com.npdinfosgroup.api.notifications.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

/** The content of a notice is checked when it is built (SCRUM-28 design, Decision 2). */
class NoticeContentTest {

	private static final List<String> COLUMNS = List.of("Proyecto", "Cliente");

	/** Optional lists default to empty. */
	@Test
	void defaultsTheOptionalLists() {
		NoticeContent content = new NoticeContent("Aviso", null, null, null, null, null);

		assertThat(content.columns()).isEmpty();
		assertThat(content.rows()).isEmpty();
	}

	/** A title is required and every row has one value per column. */
	@Test
	void rejectsAnIncompleteTable() {
		List<List<String>> shortRow = List.of(List.of("Portal Banesco"));

		assertThatThrownBy(() -> new NoticeContent(" ", null, null, null, null, null))
			.hasMessageContaining("title");
		assertThatThrownBy(() -> new NoticeContent("Aviso", null, COLUMNS, shortRow, null, null))
			.hasMessageContaining("column");
	}

	/** The action needs its text and an http(s) URL, never javascript:. */
	@Test
	void acceptsOnlyAWebLinkAsAction() {
		assertThatThrownBy(() -> new NoticeContent("Aviso", null, null, null, "Ver", null))
			.hasMessageContaining("text and its URL");
		assertThatThrownBy(() -> new NoticeContent("Aviso", null, null, null, "Ver", "javascript:alert(1)"))
			.hasMessageContaining("http(s)");
	}

}
