package com.npdinfosgroup.api.notifications.dto;

import java.util.List;

public record NoticeContent(String title, String intro, List<String> columns, List<List<String>> rows,
		String actionText, String actionUrl) {

	public NoticeContent {
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("A notice needs a title");
		}
		columns = columns == null ? List.of() : List.copyOf(columns);
		rows = rows == null ? List.of() : rows.stream().map(List::copyOf).toList();
		for (List<String> row : rows) {
			if (row.size() != columns.size()) {
				throw new IllegalArgumentException("Every row needs one value per column");
			}
		}
		if ((actionText == null) != (actionUrl == null)) {
			throw new IllegalArgumentException("The action needs both its text and its URL");
		}
		// The URL goes into an href: only web links, never javascript: or data:
		if (actionUrl != null && !actionUrl.startsWith("https://") && !actionUrl.startsWith("http://")) {
			throw new IllegalArgumentException("The action URL must be an http(s) link");
		}
	}

}
