package com.npdinfosgroup.api.reports.web;

import java.time.YearMonth;

import com.npdinfosgroup.api.reports.dto.response.MonthlyReportDetailResponse;
import com.npdinfosgroup.api.reports.service.MonthlyReportQueryService;
import com.npdinfosgroup.api.reports.service.MonthlyReportRunService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Generates a monthly report on demand, so the E2E tests and the final presentation do not wait for the month
 * to close ({@code docs/specs/SCRUM-265/design.md}, API 4). It only exists in dev mode
 * ({@code APP_DEV_MODE=true}): on Railway the route answers 404. Only the Operations administrator can call it.
 */
@RestController
@RequestMapping("/api/{version}/reports/monthly")
@ConditionalOnBooleanProperty("app.dev-mode")
@Tag(name = "Reporte mensual", description = "Altas y bajas de cada mes, solo para Operations administrator")
class MonthlyReportRunController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final MonthlyReportRunService runService;

	private final MonthlyReportQueryService queries;

	/**
	 * Creates the controller.
	 *
	 * @param runService generates a month
	 * @param queries reads it back
	 */
	MonthlyReportRunController(MonthlyReportRunService runService, MonthlyReportQueryService queries) {
		this.runService = runService;
		this.queries = queries;
	}

	/**
	 * Generates a month now from the current data, even if it is still open or already generated. A month
	 * generated before it closes is generated again by the hourly tick once it closes.
	 *
	 * @param period the month, {@code yyyy-MM}
	 * @return 200 with the month as {@code GET /reports/monthly/{period}} returns it; {@code FAILED} if the
	 *         generation failed
	 */
	@PostMapping(path = "/{period}/generation", version = "v1")
	@Operation(summary = "Generar un mes ahora (modo dev)", description = """
			Genera el reporte de un mes con los datos actuales, sin esperar al 1 del mes siguiente, aunque el \
			mes siga abierto o ya esté generado. Solo existe con `APP_DEV_MODE=true` (404 en producción) y \
			solo para Operations administrator. Pensado para las pruebas E2E y la presentación.

			- Responde como `GET /api/v1/reports/monthly/{period}`.
			- Un mes generado antes de cerrar se vuelve a generar solo cuando cierra.""")
	@ApiResponse(responseCode = "200", description = "El mes generado (o `FAILED` si falló)")
	@ApiResponse(responseCode = "400", description = "`period` no es un mes `AAAA-MM` (`INVALID_REQUEST`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "Mes posterior al actual o anterior al primero (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<MonthlyReportDetailResponse> generate(
			@Parameter(description = "Mes, `AAAA-MM`", example = "2026-12") @PathVariable
			@DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
		queries.detail(period);
		runService.run(period);
		return ResponseEntity.ok(queries.detail(period));
	}

}
