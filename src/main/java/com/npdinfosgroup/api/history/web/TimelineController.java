package com.npdinfosgroup.api.history.web;

import java.time.LocalDate;

import com.npdinfosgroup.api.history.dto.request.TimelineCriteria;
import com.npdinfosgroup.api.history.dto.response.TimelineResponse;
import com.npdinfosgroup.api.history.dto.response.TimelineSummaryResponse;
import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;
import com.npdinfosgroup.api.history.service.TimelineQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A collaborator's history on a timeline (HU-05): the filterable list and its side summary. Only the
 * Operations administrator and Sales / Customer Success reach it: {@code SecurityConfig} answers 403 to
 * the other roles.
 */
@RestController
@RequestMapping("/api/{version}/history")
@Tag(name = "Historial", description = "Cambios registrados en la auditoría")
class TimelineController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final TimelineQueryService queryService;

	/**
	 * Creates the controller.
	 *
	 * @param queryService reads the history
	 */
	TimelineController(TimelineQueryService queryService) {
		this.queryService = queryService;
	}

	/**
	 * One page of a collaborator's timeline, with the range applied and the count of each type.
	 *
	 * @param id employee id
	 * @param type only the entries of this type
	 * @param from first day included; the hire date if absent
	 * @param to last day included; today if absent
	 * @param pageable page number and size
	 * @return 200 with the page
	 */
	@GetMapping(path = "/resources/{id}/timeline", version = "v1")
	@Operation(summary = "Historial de un colaborador", description = """
			Evaluaciones, reconocimientos, incidentes y cambios de rol de un colaborador (HU-05, pantalla \
			«Historial»), 25 entradas por página, la fecha más reciente primero y, el mismo día, la última \
			registrada primero (`sort` se ignora). Operations administrator y Sales / Customer Success; \
			cualquier colaborador, también de Baja o líder NPD.

			- Filtros combinables: `type` y el rango `from`–`to` (días completos, ambos incluidos). Sin \
			`from`, el rango empieza en la fecha de inicio de contrato; sin `to`, termina hoy (o en la fecha \
			de inicio, si es posterior). `range` trae el rango aplicado, para «Desde» y «Hasta».
			- `counts` cuenta cada tipo dentro del rango **sin** aplicar `type`, para el número de cada filtro; \
			`all` es «Todos».
			- Cada entrada trae solo el detalle de su tipo (`evaluation`, `incident` o `roleChange`); los \
			otros dos son null. Un reconocimiento solo usa `title` y `description`.
			- Códigos: `type` EVALUATION, RECOGNITION, INCIDENT, ROLE_CHANGE; `evaluation.kind` PROBATION \
			(periodo de prueba) o ADDITIONAL; `incident.severity` LOW, MEDIUM, HIGH.
			- Sin entradas: `items` vacío y todos los conteos en 0 («Aún no hay historial»).""")
	@ApiResponse(responseCode = "200", description = "La página del historial")
	@ApiResponse(responseCode = "400", description = """
			El id, `type` o una fecha no tienen el formato esperado (`INVALID_REQUEST`), o `to` es anterior a \
			`from` (`VALIDATION_FAILED`, detalle en `errors`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no puede ver historiales (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El colaborador no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<TimelineResponse> timeline(@Parameter(description = "Id del colaborador") @PathVariable long id,
			@Parameter(description = "Solo las entradas de este tipo; sin él, «Todos»")
			@RequestParam(required = false) HistoryEntryType type,
			@Parameter(description = "Desde este día, incluido (yyyy-MM-dd); por defecto, la fecha de inicio de contrato")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(description = "Hasta este día, incluido (yyyy-MM-dd); por defecto, hoy")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@ParameterObject Pageable pageable) {
		return ResponseEntity.ok(queryService.findTimeline(id, new TimelineCriteria(type, from, to), pageable));
	}

	/**
	 * The side summary of a collaborator's history, which the filters do not change.
	 *
	 * @param id employee id
	 * @return 200 with the summary
	 */
	@GetMapping(path = "/resources/{id}/timeline/summary", version = "v1")
	@Operation(summary = "Resumen del historial de un colaborador", description = """
			Panel «Resumen» del historial (HU-05 CA-08), siempre sobre todo el historial: evaluación de \
			periodo de prueba (hecha o pendiente, con el día 90), última evaluación, totales de evaluaciones, \
			reconocimientos e incidentes (con la fecha del último y la severidad del último incidente) y el \
			rol actual con su nivel, desde cuándo y el anterior. El riesgo de rotación (IA) no viene: el \
			frontend muestra «Próximamente». Mismos roles que el historial.""")
	@ApiResponse(responseCode = "200", description = "El resumen")
	@ApiResponse(responseCode = "400", description = "El id no es un número (`INVALID_REQUEST`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no puede ver historiales (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El colaborador no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<TimelineSummaryResponse> summary(
			@Parameter(description = "Id del colaborador") @PathVariable long id) {
		return ResponseEntity.ok(queryService.findSummary(id));
	}

}
