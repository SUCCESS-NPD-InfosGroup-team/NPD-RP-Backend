package com.npdinfosgroup.api.history.web;

import com.npdinfosgroup.api.history.dto.request.LogEvaluationCommand;
import com.npdinfosgroup.api.history.dto.request.LogEvaluationRequest;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.service.EvaluationService;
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
 * Logs in a collaborator's history the evaluations that NPD leads report (SCRUM-249, HU-01). Only the
 * Operations administrator reaches it: {@code SecurityConfig} answers 403 to the other roles.
 */
@RestController
@RequestMapping("/api/{version}/history")
@Tag(name = "Historial", description = "Cambios registrados en la auditoría")
class EvaluationController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final EvaluationService service;

	private final CurrentUser currentUser;

	/**
	 * Creates the controller.
	 *
	 * @param service logs the evaluations
	 * @param currentUser who logs them, recorded as the author
	 */
	EvaluationController(EvaluationService service, CurrentUser currentUser) {
		this.service = service;
		this.currentUser = currentUser;
	}

	/**
	 * Logs an evaluation for a collaborator, dated today, with the user of the token as author.
	 *
	 * @param id employee id
	 * @param request Talent Review, rating, comment and who gave the feedback
	 * @return 201 with the saved entry, as the timeline returns it
	 */
	@PostMapping(path = "/resources/{id}/evaluations", version = "v1")
	@Operation(summary = "Registrar evaluación", description = """
			Registra en el historial de un colaborador una evaluación que reportó el líder NPD (HE-05-HU-01). \
			Solo Operations administrator, para cualquier colaborador que no esté de Baja. Sales / Customer \
			Success solo la consultan en el historial.
			- `talentReviewId` es obligatorio: el id de un valor activo de \
			`GET /api/v1/planner/catalogs/talent-reviews`. Uno inexistente o inactivo da `UNKNOWN_ID`.
			- `rating` es obligatorio: un número entero de 1 a 5. Con decimales (4.5) o fuera de rango da \
			`UNKNOWN_VALUE`.
			- `comment` (hasta 200 caracteres) y `feedbackSource` (hasta 50) son opcionales; se quitan los \
			espacios de los extremos antes de contar, y uno vacío se guarda sin valor.
			- Todos los errores de validación llegan juntos en `errors`.
			- El tipo lo decide el sistema: `PROBATION` si el colaborador está en periodo de prueba y aún no \
			tiene evaluación de periodo de prueba; si no, `ADDITIONAL`. Un `kind` en el cuerpo se ignora.
			- No se envía fecha: se registra con la de hoy (hora de Bogotá) y no se puede cambiar. Un `date` \
			en el cuerpo se ignora.
			- El resultado de Talent Review pasa a ser el del colaborador (la última evaluación manda), con \
			registro en la auditoría. Un formulario «Editar recurso» abierto antes recibirá 409 al guardar.
			- La respuesta es la entrada tal como la devuelve el historial (`type = EVALUATION`, `evaluation` \
			con `kind`, `talentReview`, `rating` y `feedbackSource`; el comentario en `description`), para \
			añadirla a la lista sin volver a pedirla. No se puede editar ni borrar.""")
	@ApiResponse(responseCode = "201", description = "Evaluación registrada")
	@ApiResponse(responseCode = "400", description = """
			Un campo vacío, demasiado largo o fuera de sus valores (`VALIDATION_FAILED`, detalle en `errors` \
			con `REQUIRED`, `UNKNOWN_ID`, `UNKNOWN_VALUE` o `TOO_LONG`), o el id o el cuerpo no tienen el \
			formato esperado (`INVALID_REQUEST`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El colaborador no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			No se guardó nada: el colaborador está de Baja (`COLLABORATOR_TERMINATED`), u otra persona \
			registró su evaluación de periodo de prueba o guardó su registro al mismo tiempo \
			(`CONCURRENT_MODIFICATION`; al reintentar, la evaluación queda como adicional)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<TimelineEntryResponse> log(@Parameter(description = "Id del colaborador") @PathVariable long id,
			@RequestBody LogEvaluationRequest request) {
		TimelineEntryResponse entry = service.log(new LogEvaluationCommand(id, request.talentReviewId(),
				request.rating(), request.comment(), request.feedbackSource(), currentUser.username()));
		return ResponseEntity.status(HttpStatus.CREATED).body(entry);
	}

}
