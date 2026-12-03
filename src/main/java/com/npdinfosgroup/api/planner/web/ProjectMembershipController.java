package com.npdinfosgroup.api.planner.web;

import com.npdinfosgroup.api.planner.dto.request.AssignMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.AssignMembersRequest;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersCommand;
import com.npdinfosgroup.api.planner.dto.request.RemoveMembersRequest;
import com.npdinfosgroup.api.planner.dto.response.AssignMembersResponse;
import com.npdinfosgroup.api.planner.dto.response.AssignmentCandidatesResponse;
import com.npdinfosgroup.api.planner.dto.response.RemoveMembersResponse;
import com.npdinfosgroup.api.planner.service.AssignmentCandidateService;
import com.npdinfosgroup.api.planner.service.ProjectMembershipService;
import com.npdinfosgroup.api.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The team of a project (HU-08): who can join it, and adding, moving or removing people. Only the Operations
 * administrator ({@code SecurityConfig}).
 */
@RestController
@RequestMapping("/api/{version}/planner/projects/{projectId}")
@Tag(name = "Equipo del proyecto", description = "Agregar, mover y quitar colaboradores de un proyecto")
class ProjectMembershipController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final AssignmentCandidateService candidateService;

	private final ProjectMembershipService membershipService;

	private final CurrentUser currentUser;

	/**
	 * Creates the controller.
	 *
	 * @param candidateService reads the people who can join a project
	 * @param membershipService adds, moves or removes people of a project
	 * @param currentUser who is calling, recorded in the audit
	 */
	ProjectMembershipController(AssignmentCandidateService candidateService, ProjectMembershipService membershipService,
			CurrentUser currentUser) {
		this.candidateService = candidateService;
		this.membershipService = membershipService;
		this.currentUser = currentUser;
	}

	/**
	 * The people who can be added to a project, for "Agregar colaboradores".
	 *
	 * @param projectId the project
	 * @param text name or employee number to look for
	 * @param pageable page number and size
	 * @return 200 with the page
	 */
	@GetMapping(path = "/candidates", version = "v1")
	@Operation(summary = "Candidatos para agregar al proyecto", description = """
			Personas que se pueden agregar al proyecto (HU-08 CA-01, «Agregar colaboradores»), 25 por página: \
			todas menos las de Baja y las que ya están en él. Solo Operations administrator.

			- Orden fijo (`sort` se ignora): primero las «Sin proyecto», luego el resto, por nombre.
			- `client` y `project` no null = su proyecto actual: al agregarla, cambia de proyecto.
			- `q` busca sin distinguir mayúsculas ni acentos, como «Buscar y filtrar recursos».
			- `withoutProject`: las «Sin proyecto» de todas las páginas. `version` se envía al asignar.""")
	@ApiResponse(responseCode = "200", description = "La página de candidatos")
	@ApiResponse(responseCode = "400", description = "El id no es un número (`INVALID_REQUEST`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El proyecto no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<AssignmentCandidatesResponse> candidates(
			@Parameter(description = "Id del proyecto") @PathVariable long projectId,
			@Parameter(description = "Nombre o N° de empleado a buscar")
			@RequestParam(name = "q", required = false) String text,
			@ParameterObject Pageable pageable) {
		return ResponseEntity.ok(candidateService.findCandidates(projectId, text, pageable));
	}

	/**
	 * Adds or moves several people to a project at once, for "Agregar colaboradores" and the bulk action of
	 * Recursos.
	 *
	 * @param projectId the project
	 * @param request shared values and the members, each with its version and its own values
	 * @return 200 with the summary
	 */
	@PostMapping(path = "/members", version = "v1")
	@Operation(summary = "Agregar o mover colaboradores al proyecto", description = """
			Asigna varias personas al proyecto (HU-08 CA-02 a CA-05), de 1 a 100. Solo Operations administrator.

			- `defaults`: líder NPD, rol, laptop y fecha final para todas. Cada persona de `members` puede \
			repetir cualquiera de esos campos para cambiarlo solo para ella.
			- Fecha final: la de la persona, si no la de `defaults`, si no la del contrato del proyecto; o \
			`indefinite = true`. No puede haber pasado.
			- El líder sigue las reglas de «Editar recurso»: siempre un líder NPD, también el actual (`NOT_NPD_LEADER`).
			- Quien venía de otro proyecto cambia de proyecto y pierde su contacto por cliente; la laptop se \
			conserva si no se elige otra.
			- Todo o nada: con un error no se guarda a nadie. Los errores de una persona traen `employeeId` e \
			`index` (su posición en `members`); los de un valor compartido, `field` = `defaults.<campo>`.
			- Cada persona lleva la `version` de la lista; si otra persona la guardó después, responde 409 con \
			`members`: `employeeId`, `index`, `currentVersion`, `updatedBy` y `updatedAt` de cada una.
			- Cada cambio queda en la auditoría de la persona, como en «Editar recurso».""")
	@ApiResponse(responseCode = "200", description = "Personas asignadas, con `added` (estaban «Sin proyecto») y `moved`")
	@ApiResponse(responseCode = "400", description = """
			Datos inválidos (`VALIDATION_FAILED`, detalle en `errors`): por persona `TERMINATED`, \
			`ALREADY_IN_PROJECT`, `DUPLICATED`, `UNKNOWN_ID`, errores del líder, catálogos y fecha; `members` \
			vacío o con más de 100 (`REQUIRED`, `TOO_MANY`); proyecto inactivo (`INACTIVE_PROJECT`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El proyecto no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = "Otra persona guardó a alguien de la lista (`CONCURRENT_MODIFICATION`, con `members`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<AssignMembersResponse> assign(@Parameter(description = "Id del proyecto") @PathVariable long projectId,
			@RequestBody AssignMembersRequest request) {
		return ResponseEntity.ok(membershipService.assign(new AssignMembersCommand(projectId, request, currentUser.username())));
	}

	/**
	 * Removes several people from a project at once (CA-06): each one becomes «Sin proyecto».
	 *
	 * @param projectId the project
	 * @param request the people, each with its version
	 * @return 200 with each person and its new version
	 */
	@PostMapping(path = "/members/removal", version = "v1")
	@Operation(summary = "Quitar colaboradores del proyecto", description = """
			Quita varias personas del proyecto (HU-08 CA-06), de 1 a 100. Solo Operations administrator.

			- Cada persona queda «Sin proyecto»: se borran el proyecto, el líder NPD, el rol en el cliente, la \
			fecha final y el contacto por cliente; la laptop se conserva.
			- Es `POST` y no `DELETE` porque lleva varias personas con su `version` en el cuerpo.
			- Todo o nada. Errores por persona con `employeeId` e `index`: `NOT_IN_PROJECT` (no está en este \
			proyecto), `DUPLICATED`, `UNKNOWN_ID`, `version` `REQUIRED`.
			- Si otra persona guardó a alguien después de leer la lista, responde 409 con `members`, igual que \
			al agregar.
			- Cada cambio queda en la auditoría de la persona.""")
	@ApiResponse(responseCode = "200", description = "Personas quitadas, con su nueva `version`")
	@ApiResponse(responseCode = "400", description = """
			Datos inválidos (`VALIDATION_FAILED`, detalle en `errors`): `NOT_IN_PROJECT`, `DUPLICATED`, \
			`UNKNOWN_ID`; `members` vacío o con más de 100 (`REQUIRED`, `TOO_MANY`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "El proyecto no existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = "Otra persona guardó a alguien de la lista (`CONCURRENT_MODIFICATION`, con `members`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<RemoveMembersResponse> remove(@Parameter(description = "Id del proyecto") @PathVariable long projectId,
			@RequestBody RemoveMembersRequest request) {
		return ResponseEntity.ok(membershipService.remove(new RemoveMembersCommand(projectId, request, currentUser.username())));
	}

}
