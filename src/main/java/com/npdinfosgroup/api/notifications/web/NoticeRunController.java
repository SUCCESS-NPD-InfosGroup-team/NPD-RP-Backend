package com.npdinfosgroup.api.notifications.web;

import java.time.Clock;
import java.time.LocalDate;

import com.npdinfosgroup.api.notifications.dto.NoticeRunResponse;
import com.npdinfosgroup.api.notifications.service.NoticeRunResult;
import com.npdinfosgroup.api.notifications.service.NoticeRunService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs the e-mail notices on demand, so the E2E tests (SCRUM-270) do not wait for the daily schedule
 * ({@code docs/specs/SCRUM-27/design.md} Decision 5). It only exists in dev mode ({@code APP_DEV_MODE=true}):
 * on Railway the route answers 404. Only the Operations administrator can call it.
 */
@RestController
@RequestMapping("/api/{version}/notifications/runs")
@ConditionalOnBooleanProperty("app.dev-mode")
@Tag(name = "Avisos por correo", description = "Corrida manual de los avisos (solo en modo dev)")
class NoticeRunController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final NoticeRunService runService;

	private final Clock clock;

	/**
	 * Creates the controller.
	 *
	 * @param runService runs the notices of a day
	 * @param clock the application clock, for today in Bogota
	 */
	NoticeRunController(NoticeRunService runService, Clock clock) {
		this.runService = runService;
		this.clock = clock;
	}

	/**
	 * Runs the notices of a day now, without claiming it: a notice already sent is still never sent again.
	 * The e-mails are delivered before the answer, so a test can read the fake mail server right after it.
	 *
	 * @param date the day to run as; today in Bogota if absent
	 * @return 200 with how many notices were recorded and how their delivery went
	 */
	@PostMapping(version = "v1")
	@Operation(summary = "Correr los avisos ahora (modo dev)", description = """
			Ejecuta los avisos por correo de un día como lo haría el envío diario, sin esperar la hora \
			programada. Solo existe con `APP_DEV_MODE=true` (404 en producción) y solo para el \
			administrador de Operaciones. Pensado para las pruebas E2E.

			- `date` (opcional, `AAAA-MM-DD`): corre como si fuera ese día, p. ej. 30 días antes de un \
			fin de contrato. Sin él, usa el día de hoy en Bogotá.
			- No marca el día como corrido: el envío diario de ese día sigue ocurriendo. Un aviso ya \
			enviado nunca se envía de nuevo.
			- Los correos se envían antes de responder.""")
	@ApiResponse(responseCode = "200", description = "Avisos registrados y cómo fue su envío")
	@ApiResponse(responseCode = "400", description = "`date` no es una fecha `AAAA-MM-DD`",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es administrador de Operaciones (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<NoticeRunResponse> run(@Parameter(description = "Día a correr, `AAAA-MM-DD`; hoy si se omite")
	@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		NoticeRunResult result = runService.runNow(date == null ? LocalDate.now(clock) : date);
		return ResponseEntity.ok(new NoticeRunResponse(result.recorded(), result.sent(), result.pending(),
				result.failed()));
	}

}
