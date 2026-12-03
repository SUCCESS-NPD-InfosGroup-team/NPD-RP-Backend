package com.npdinfosgroup.api.notifications.dto;

import java.util.Arrays;
import java.util.Objects;

public record EmailAttachment(String fileName, String contentType, byte[] content) {

	public EmailAttachment {
		if (fileName == null || fileName.isBlank()) {
			throw new IllegalArgumentException("An attachment needs a file name");
		}
		if (contentType == null || contentType.isBlank()) {
			throw new IllegalArgumentException("An attachment needs a content type");
		}
		Objects.requireNonNull(content, "content");
		content = content.clone();
	}

	@Override
	public byte[] content() {
		return content.clone();
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof EmailAttachment that && fileName.equals(that.fileName)
				&& contentType.equals(that.contentType) && Arrays.equals(content, that.content);
	}

	@Override
	public int hashCode() {
		return Objects.hash(fileName, contentType, Arrays.hashCode(content));
	}

	@Override
	public String toString() {
		return "EmailAttachment[fileName=" + fileName + ", contentType=" + contentType + ", bytes=" + content.length
				+ "]";
	}

}
