package com.npdinfosgroup.api.history.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Incidente que reportó el líder NPD. Sin fecha: se registra con la de hoy")
public record LogIncidentRequest(
		@Schema(description = "Título, obligatorio, hasta 50 caracteres", example = "Ausencia sin aviso en jornada con el cliente") String title,
		@Schema(description = "Tipo, obligatorio: ATTENDANCE = Asistencia, CONDUCT = Conducta, WORK_QUALITY = Calidad del trabajo, OTHER = Otro (explícalo en la descripción)",
				example = "ATTENDANCE") String type,
		@Schema(description = "Severidad, obligatoria: LOW = Baja, MEDIUM = Media, HIGH = Alta", example = "MEDIUM") String severity,
		@Schema(description = "Descripción, obligatoria, hasta 200 caracteres",
				example = "Se acordó avisar al líder y al contacto del cliente ante cualquier ausencia.") String description) {
}
