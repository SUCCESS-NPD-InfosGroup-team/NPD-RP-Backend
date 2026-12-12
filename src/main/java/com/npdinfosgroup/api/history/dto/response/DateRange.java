package com.npdinfosgroup.api.history.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

public record DateRange(@Schema(description = "Primer día incluido", example = "2024-11-04") LocalDate from,
		@Schema(description = "Último día incluido", example = "2026-12-03") LocalDate to) {
}
