package com.npdinfosgroup.api.insights.web;

import com.npdinfosgroup.api.insights.dto.DashboardSummaryResponse;
import com.npdinfosgroup.api.insights.service.DashboardService;
import com.npdinfosgroup.api.planner.dto.request.ResourceCountFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Tablero (HE-07): the figures the Operations administrator sees at a glance. Read only; only that
 * role can open it (CA-08 of SCRUM-256).
 */
@RestController
@RequestMapping("/api/{version}/insights/dashboard")
@Tag(name = "Tablero", description = "Indicadores y gráficos del Tablero, solo para Operations administrator")
class DashboardController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final DashboardService dashboard;

	/**
	 * Creates the controller.
	 *
	 * @param dashboard builds the figures
	 */
	DashboardController(DashboardService dashboard) {
		this.dashboard = dashboard;
	}

	/**
	 * The charts by client, status, situation, role and gender, the four cards and the «Vencimientos
	 * próximos» panel of the Tablero, calculated from the current data on each request, optionally only
	 * over the people of a client, a status or a role (SCRUM-262).
	 *
	 * @param clientId only the people of this client
	 * @param status only the people with this status code
	 * @param clientRoleId only the people with this role in the client
	 * @param withoutClientRole {@code true} for only the people without a role in the client
	 * @return 200 with the cards and the charts; also 200 without collaborators, with every number in 0
	 * @throws com.npdinfosgroup.api.shared.exception.ValidationException 400 if the status is unknown, or a
	 * role comes with {@code withoutClientRole=true}
	 */
	@GetMapping(path = "/summary", version = "v1")
	@Operation(summary = "Resumen del Tablero", description = """
			Gráficos por cliente, estado, situación, rol y género, las cuatro tarjetas y el panel \
			«Vencimientos próximos» del Tablero (HE-07 HU-01, HU-02, HU-03 y HU-04). Sin parámetros: \
			resume toda la base, sin filtros. Solo Operations administrator, solo lectura.

			Filtros opcionales (SCRUM-262): `clientId`, `status` y `clientRoleId` o `withoutClientRole`. Con \
			filtros, cada cifra cuenta solo a las personas que coinciden y mantiene su regla: `statuses` y \
			`genders` siguen con todas sus barras (0 si nadie coincide), `activeProjects` cuenta solo los \
			proyectos del cliente y `upcomingEnds` solo los fines del cliente; con `status` o un rol, solo \
			los fines de esas personas, sin fines de contrato. Un id que no existe no es error: todo da 0.

			- `clients`: cada cliente con colaboradores, de mayor a menor y, si empatan, por nombre. Cada \
			colaborador cuenta una vez, en el cliente de su proyecto, aunque el proyecto esté inactivo. No \
			cuentan los de Baja ni los que no tienen proyecto. El número coincide con Recursos filtrado por \
			ese cliente sin Baja. Se devuelven todos los clientes con su nombre completo. El cliente \
			importado «No especificado» (personas importadas sin cliente ni proyecto) no es una barra ni \
			cuenta en `indicators.clients`; sus personas sí cuentan en `activeResources`.
			- `indicators.activeResources`: todos los que no están de Baja (Licencia incluida), con o sin \
			proyecto. `clients` es el número de clientes del gráfico, `activeProjects` los proyectos \
			activos con o sin equipo e `internalClients` los clientes internos del gráfico.
			- `indicators.dueIn30Days`: fines de contrato, de asignación y de periodo de prueba entre hoy y \
			hoy + 30 días. No cuenta inicios de vacaciones ni pendientes de confirmación. Es el número de \
			filas de `upcomingEnds`.
			- `indicators.withoutClientRole`: los que no están de Baja y no tienen rol en el cliente; \
			`withoutClientRolePercent` es su porcentaje sobre `activeResources`, entero y redondeado.
			- `statuses`: todos los estados del catálogo en su orden (Activo, Licencia, Baja), con 0 si no \
			hay nadie. Cuenta todos los registros, Baja incluida.
			- `situations`: siempre las cuatro situaciones en orden (Asignado, Pendiente de confirmación, \
			Sin proyecto, Líder NPD), con 0 si no hay nadie. Sin Baja; suman `activeResources`. Un líder NPD \
			sin proyecto es Líder NPD, no Sin proyecto, como en Recursos.
			- `roles`: cada rol en el cliente con colaboradores, de mayor a menor y, si empatan, por nombre, \
			sin Baja y sin agrupar en «Otros». Los que no tienen rol son `indicators.withoutClientRole` (la \
			barra «No especificado»); sumados a los roles dan `activeResources`.
			- `genders`: los géneros activos del catálogo en su orden (Femenino, Masculino), con 0 si no \
			hay nadie, y al final siempre `NO_ESPECIFICADO` («No especificado»): quien no tiene género o \
			tiene uno inactivo. Sin Baja; suman `activeResources`. Solo totales, sin lista de personas.
			- `upcomingEnds`: esos fines, todos y sin paginar, por fecha. Cada fila es la misma de «Arribos \
			próximos» (mismo id y campos); un fin de contrato es una fila por proyecto, con su equipo sin \
			Baja en `resourceCount`. Los de Baja no dan filas.
			- Sin colaboradores responde 200 con `clients`, `roles` y `upcomingEnds` vacíos y todos los \
			números en 0.
			- Se calcula en cada petición; las fechas usan la zona America/Bogota.""")
	@ApiResponse(responseCode = "200", description = "Las tarjetas y los gráficos")
	@ApiResponse(responseCode = "400", description = "`status` desconocido, o `clientRoleId` con `withoutClientRole=true` (`VALIDATION_FAILED`, detalle en `errors`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "500", description = "Error inesperado, por ejemplo sin base de datos (`INTERNAL_ERROR`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<DashboardSummaryResponse> summary(
			@Parameter(description = "Solo las personas de este cliente (en sus proyectos)")
			@RequestParam(required = false) Long clientId,
			@Parameter(description = "Solo las personas con este estado: ACTIVO, LICENCIA o BAJA")
			@RequestParam(required = false) String status,
			@Parameter(description = "Solo las personas con este rol en el cliente (catálogo clientRoles)")
			@RequestParam(required = false) Long clientRoleId,
			@Parameter(description = "true: solo quien no tiene rol en el cliente («No especificado»)")
			@RequestParam(defaultValue = "false") boolean withoutClientRole) {
		return ResponseEntity
			.ok(dashboard.summary(new ResourceCountFilter(clientId, status, clientRoleId, withoutClientRole)));
	}

}
