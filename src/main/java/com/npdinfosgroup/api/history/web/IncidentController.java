package com.npdinfosgroup.api.history.web;

import com.npdinfosgroup.api.history.dto.request.LogIncidentCommand;
import com.npdinfosgroup.api.history.dto.request.LogIncidentRequest;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.service.IncidentService;
import com.npdinfosgroup.api.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Logs in a collaborator's history the incidents that NPD leads report by email (SCRUM-251, HU-03). Only the
 * Operations administrator reaches it: {@code SecurityConfig} answers 403 to the other roles.
 */
@RestController
@RequestMapping("/api/{version}/history")
@Tag(name = "Historial", description = "Cambios registrados en la auditoría")
class IncidentController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final IncidentService service;

	private final CurrentUser currentUser;

	/**
	 * Creates the controller.
	 *
	 * @param service logs the incidents
	 * @param currentUser who logs them, recorded as the author
	 */
	IncidentController(IncidentService service, CurrentUser currentUser) {
		this.service = service;
		this.currentUser = currentUser;
	}

	/**
	 * Logs an incident for a collaborator, dated today, with the user of the token as author.
	 *
	 * @param id employee id
	 * @param request title, type, severity and description
	 * @return 201 with the saved entry, as the timeline returns it
	 */
	@PostMapping(path = "/resources/{id}/incidents", version = "v1")
	@Operation(summary = "Registrar incidente", description = """
			Registra en el historial de un colaborador un incidente que el líder NPD reportó por correo \
			(HE-05-HU-03). Solo Operations administrator, para cualquier colaborador que no esté de Baja \
			(también líderes NPD). Sales / Customer Success solo lo consultan en el historial.
			- `title` (hasta 50 caracteres) y `description` (hasta 200) son obligatorios; se quitan los \
			espacios de los extremos antes de contar.
			- `type` es obligatorio: `ATTENDANCE` (Asistencia), `CONDUCT` (Conducta), `WORK_QUALITY` \
			(Calidad del trabajo) u `OTHER` (Otro; la descripción explica de qué se trata).
			- `severity` es obligatoria: `LOW` (Baja), `MEDIUM` (Media) o `HIGH` (Alta).
			- Un código fuera de su lista da `UNKNOWN_VALUE` en su campo. Todos los errores de validación \
			llegan juntos en `errors`.
			- No se envía fecha: se registra con la de hoy (hora de Bogotá) y no se puede cambiar. Un `date` \
			en el cuerpo se ignora.
			- El autor es el usuario que registra; el líder NPD no se guarda.
			- La respuesta es la entrada tal como la devuelve el historial (`type = INCIDENT`, `incident` con \
			`type` y `severity`, `loggedBy`, `loggedAt`), para añadirla a la lista sin volver a pedirla. No se \
			puede editar ni borrar.""")
	@ApiResponse(responseCode = "201", description = "Incidente registrado")
	@ApiResponse(responseCode = "400", description = """
			Un campo vacío, demasiado largo o con un código fuera de su lista (`VALIDATION_FAILED`, detalle en \
			`errors` con `REQUIRED`, `TOO_LONG` o `UNKNOWN_VALUE`), o el id o el cuerpo no tienen el formato \
			esperado (`INVALID_REQUEST`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El colaborador no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = "El colaborador está de Baja; no se guardó nada (`COLLABORATOR_TERMINATED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<TimelineEntryResponse> log(@Parameter(description = "Id del colaborador") @PathVariable long id,
			@RequestBody LogIncidentRequest request) {
		TimelineEntryResponse entry = service.log(new LogIncidentCommand(id, request.title(), request.type(),
				request.severity(), request.description(), currentUser.username()));
		return ResponseEntity.status(HttpStatus.CREATED).body(entry);
	}

}
