package com.npdinfosgroup.api.history.dto.request;

public record LogRecognitionCommand(long employeeId, String title, String description, String actor) {
}
