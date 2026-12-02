package com.npdinfosgroup.api.planner.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Líder NPD a registrar: solo su registro de empleado, sin proyecto ni usuario")
public record RegisterNpdLeadRequest(
		@Schema(description = "N° de empleado; único", example = "1124") @NotBlank @Size(max = 20) String employeeNumber,
		@Schema(description = "Nombre de empleado", example = "Marisol Herrera") @NotBlank @Size(max = 150) String name,
		@Schema(description = "Correo del recurso; opcional, no se le envía ningún correo", example = "marisol.herrera@infosgroup.com") @Email @Size(max = 254) String email,
		@Schema(description = "Posición en Infosgroup (catálogo positions)") @NotNull Long positionId,
		@Schema(description = "Modalidad laboral (catálogo workModes)") @NotNull Short workModeId,
		@Schema(description = "Género (catálogo genders)") @NotNull Short genderId,
		@Schema(description = "Fecha de inicio de contrato", example = "2018-03-12") @NotNull LocalDate hireDate,
		@Schema(description = "Estado", allowableValues = { "ACTIVO", "LICENCIA" }) @NotBlank String status) {
}
