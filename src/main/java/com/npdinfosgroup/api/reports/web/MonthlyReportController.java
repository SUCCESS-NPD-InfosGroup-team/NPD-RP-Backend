package com.npdinfosgroup.api.reports.web;

import java.time.YearMonth;

import com.npdinfosgroup.api.reports.dto.request.MonthlyReportDownloadRequest;
import com.npdinfosgroup.api.reports.dto.response.MonthlyMovementResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportDetailResponse;
import com.npdinfosgroup.api.reports.dto.response.MonthlyReportSummaryResponse;
import com.npdinfosgroup.api.reports.service.MonthlyMovementQueryService;
import com.npdinfosgroup.api.reports.service.MonthlyReportDownloadService;
import com.npdinfosgroup.api.reports.service.MonthlyReportQueryService;
import com.npdinfosgroup.api.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The «Reporte mensual» tab of the Tablero (HE-06 HU-02, SCRUM-265): the months, one month with its 12-month
 * chart, and its movements; and the record of its downloads (HE-06 HU-03, SCRUM-105). Only the Operations
 * administrator can open it (spec CA-03).
 */
@RestController
@RequestMapping("/api/{version}/reports/monthly")
@Tag(name = "Reporte mensual", description = "Altas y bajas de cada mes, solo para Operations administrator")
class MonthlyReportController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final MonthlyReportQueryService queries;

	private final MonthlyMovementQueryService movements;

	private final MonthlyReportDownloadService downloads;

	/**
	 * Creates the controller.
	 *
	 * @param queries reads the months
	 * @param movements reads the movements of a month
	 * @param downloads records the downloads of a month
	 */
	MonthlyReportController(MonthlyReportQueryService queries, MonthlyMovementQueryService movements,
			MonthlyReportDownloadService downloads) {
		this.queries = queries;
		this.movements = movements;
		this.downloads = downloads;
	}

	/**
	 * The months of the selector, newest first, each with its status.
	 *
	 * @param pageable page and size, 12 by default
	 * @return 200 with the page of months
	 */
	@GetMapping(version = "v1")
	@Operation(summary = "Meses del reporte mensual", description = """
			Los meses del selector «Mes» (HE-06 HU-02 CA-04), del más reciente al más antiguo: desde el mes \
			actual, que está `NOT_GENERATED` hasta que cierra, hasta el primer mes con reporte. Cada mes trae \
			su estado (CA-02) y, si está generado, sus cifras.

			- `GENERATED`: `generatedAt`, `total`, `hires` (altas) y `departures` (bajas).
			- `NOT_GENERATED`: sin cifras; `nextAttemptAt` es cuándo se generará (el 1 del mes siguiente a \
			las 06:00, Bogotá).
			- `FAILED`: la generación falló; sin cifras; se reintenta cada hora y `nextAttemptAt` es el \
			próximo intento.
			- `size` por defecto 12, máximo 100. Las horas van con la zona de Bogotá.""")
	@ApiResponse(responseCode = "200", description = "Los meses")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<PageResponse<MonthlyReportSummaryResponse>> months(
			@ParameterObject @PageableDefault(size = 12) Pageable pageable) {
		return ResponseEntity.ok(queries.months(pageable));
	}

	/**
	 * One month with its figures and the 12-month chart.
	 *
	 * @param period the month, {@code yyyy-MM}
	 * @return 200 with the month, also when it is not generated or failed
	 */
	@GetMapping(path = "/{period}", version = "v1")
	@Operation(summary = "Reporte de un mes", description = """
			Las cifras de un mes y el gráfico de barras pareadas de los últimos 12 meses (HE-06 HU-02 CA-01, \
			CA-02).

			- `total`: colaboradores con proyecto al cierre del mes (sin Baja, con Licencia y líderes NPD). \
			`hires`: no estaban en el reporte anterior. `departures`: quedaron Sin proyecto en el mes (los \
			quitaron del proyecto o pasaron a Baja). `netChange` = `hires` − `departures`.
			- `series`: los 12 meses que terminan en el mes actual (o en `period`, si es más antiguo), del \
			más antiguo al más reciente. Un mes sin reporte generado tiene `hires` y `departures` en `null` \
			(sin barra), no en 0.
			- Un mes `NOT_GENERATED` o `FAILED` responde 200 con su estado, `nextAttemptAt` y las cifras en \
			`null`, para mostrar su estado sin un gráfico vacío.""")
	@ApiResponse(responseCode = "200", description = "El mes")
	@ApiResponse(responseCode = "400", description = "`period` no es un mes `AAAA-MM` (`INVALID_REQUEST`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "Mes posterior al actual o anterior al primero (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<MonthlyReportDetailResponse> detail(
			@Parameter(description = "Mes, `AAAA-MM`", example = "2026-12") @PathVariable
			@DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
		return ResponseEntity.ok(queries.detail(period));
	}

	/**
	 * The movements of a generated month, 25 per page.
	 *
	 * @param period the month, {@code yyyy-MM}
	 * @param pageable page and size, 25 by default
	 * @return 200 with the page of movements
	 */
	@GetMapping(path = "/{period}/movements", version = "v1")
	@Operation(summary = "Movimientos de un mes", description = """
			La tabla «Movimientos del mes» (HE-06 HU-02 CA-05): altas y bajas de un mes generado, por fecha y \
			luego por nombre. `size` por defecto 25, máximo 100. `totalElements` es altas + bajas.

			- `type`: `HIRE` (Alta) o `DEPARTURE` (Baja).
			- `reason.code`: `NEW_IN_REPORT` («Nuevo en el reporte»), `REMOVED_FROM_PROJECT` («Quitado del \
			proyecto»), `PROJECT_DEACTIVATED` («Proyecto desactivado») o `TERMINATED` («Estado Baja · \
			<motivo de desvinculación>»).
			- `client`, `project`, `npdLead`: en una alta, los actuales al generar el reporte; en una baja, \
			los que dejó. Como texto, tal como estaban: no cambian si después se editan.""")
	@ApiResponse(responseCode = "200", description = "Los movimientos")
	@ApiResponse(responseCode = "400", description = "`period` no es un mes `AAAA-MM` (`INVALID_REQUEST`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "Mes fuera de rango o no generado (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<PageResponse<MonthlyMovementResponse>> movements(
			@Parameter(description = "Mes, `AAAA-MM`", example = "2026-12") @PathVariable
			@DateTimeFormat(pattern = "yyyy-MM") YearMonth period,
			@ParameterObject Pageable pageable) {
		return ResponseEntity.ok(movements.movements(period, pageable));
	}

	/**
	 * Records a download of a generated month in the audit log.
	 *
	 * @param period the month, {@code yyyy-MM}
	 * @param request the format of the file
	 * @return 204 once it is recorded
	 */
	@PostMapping(path = "/{period}/downloads", version = "v1")
	@Operation(summary = "Registrar la descarga de un mes", description = """
			Deja en la auditoría la descarga de un mes generado (HE-06 HU-03 CA-03): quién (`actor`, el usuario \
			de Keycloak), cuándo, el mes y el formato. La pantalla lo llama antes de armar el archivo con los \
			mismos datos que muestra (CA-02) y no entrega el archivo si falla.

			- `format`: `XLSX` o `PDF` (CA-01).
			- En `audit_log` queda una acción `DOWNLOAD` de `monthly_report` (el id del reporte) con los \
			campos `period` y `format` como valor nuevo.""")
	@ApiResponse(responseCode = "204", description = "La descarga quedó registrada", content = @Content)
	@ApiResponse(responseCode = "400", description = """
			`period` no es un mes `AAAA-MM` o el cuerpo no es JSON (`INVALID_REQUEST`), o falta `format` o no \
			es `XLSX` ni `PDF` (`VALIDATION_FAILED`, detalle en `errors`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "Mes fuera de rango o no generado (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<Void> download(
			@Parameter(description = "Mes, `AAAA-MM`", example = "2026-12") @PathVariable
			@DateTimeFormat(pattern = "yyyy-MM") YearMonth period,
			@RequestBody MonthlyReportDownloadRequest request) {
		downloads.record(period, request);
		return ResponseEntity.noContent().build();
	}

}
