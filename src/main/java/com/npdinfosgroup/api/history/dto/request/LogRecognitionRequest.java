package com.npdinfosgroup.api.history.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Reconocimiento que reportó el líder NPD. Sin fecha: se registra con la de hoy")
public record LogRecognitionRequest(
		@Schema(description = "Título, obligatorio, hasta 50 caracteres", example = "Reconocimiento de Banesco") String title,
		@Schema(description = "Descripción, obligatoria, hasta 200 caracteres",
				example = "El cliente destacó su trabajo en la salida a producción.") String description) {
}
