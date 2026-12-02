package com.npdinfosgroup.api.planner.web;

import java.net.URI;

import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateCommand;
import com.npdinfosgroup.api.planner.dto.request.ExtendEndDateRequest;
import com.npdinfosgroup.api.planner.dto.request.RegisterNpdLeadCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterNpdLeadRequest;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.RegisterResourceRequest;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.TerminateResourceRequest;
import com.npdinfosgroup.api.planner.dto.request.TerminationRequest;
import com.npdinfosgroup.api.planner.dto.request.UpdateResourceCommand;
import com.npdinfosgroup.api.planner.dto.request.UpdateResourceRequest;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import com.npdinfosgroup.api.planner.dto.response.ItemsResponse;
import com.npdinfosgroup.api.planner.dto.response.ResourceResponse;
import com.npdinfosgroup.api.planner.service.NpdLeadRegistrationService;
import com.npdinfosgroup.api.planner.service.ResourceQueryService;
import com.npdinfosgroup.api.planner.service.ResourceRegistrationService;
import com.npdinfosgroup.api.planner.service.ResourceUpdateService;
import com.npdinfosgroup.api.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Resources of the planner: registering a collaborator (with or without project) or an NPD lead,
 * reading their record, editing it, registering their departure and extending their expired end date.
 */
@RestController
@RequestMapping("/api/{version}/planner/resources")
@Tag(name = "Recursos", description = "Colaboradores de NPD y su proyecto actual")
class ResourceController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final ResourceRegistrationService registrationService;

	private final ResourceQueryService queryService;

	private final ResourceUpdateService updateService;

	private final NpdLeadRegistrationService npdLeadRegistration;

	private final CurrentUser currentUser;

	/**
	 * Creates the controller.
	 *
	 * @param registrationService registers resources
	 * @param queryService reads resources
	 * @param updateService edits resources
	 * @param npdLeadRegistration registers NPD leads
	 * @param currentUser who makes the request, for the audit log
	 */
	ResourceController(ResourceRegistrationService registrationService, ResourceQueryService queryService,
			ResourceUpdateService updateService, NpdLeadRegistrationService npdLeadRegistration,
			CurrentUser currentUser) {
		this.registrationService = registrationService;
		this.queryService = queryService;
		this.updateService = updateService;
		this.npdLeadRegistration = npdLeadRegistration;
		this.currentUser = currentUser;
	}

	/**
	 * Registers a collaborator and, optionally, their current project. Only an Operations
	 * administrator can do it; the creation is audited with their username.
	 *
	 * @param request the collaborator and, if any, their assignment to an existing project
	 * @return 201 with the record and its location
	 */
	@PostMapping(version = "v1")
	@Operation(summary = "Registrar recurso", description = """
			Registra un colaborador y, si ya tiene uno, su proyecto (HU-01). Solo Operations administrator.

			- `assignment = null` es «Sin proyecto por ahora»: no se piden proyecto, líder ni fecha final.
			- Con `assignment` son obligatorios `projectId` (proyecto existente y activo; el cliente sale \
			de él), `leaderId` y `endDate` (no pasada) o `indefinite = true`.
			- `leaderId` es un líder NPD que no está de Baja, de `GET /api/v1/planner/resources/npd-leads`;otro empleado da `NOT_NPD_LEADER`.
			- Con `status = BAJA` son obligatorios `termination.date` (no antes de `hireDate`) y \
			`termination.reasonId`, y el recurso se guarda sin proyecto aunque llegue `assignment`.
			- `onProbation` es obligatorio: indica si entra en periodo de prueba. `probationEndDate` \
			(día 90 desde `hireDate`) la calcula el sistema y se devuelve siempre.
			- La situación (Asignado, Pendiente de confirmación, Sin proyecto) no se envía: la calcula el \
			sistema.
			- Todos los errores de validación llegan juntos en `errors`. Si el único problema es el \
			N° de empleado repetido, la respuesta es 409.""")
	@ApiResponse(responseCode = "201", description = "Recurso registrado; `Location` apunta a su registro")
	@ApiResponse(responseCode = "400", description = """
			Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`; el líder puede dar `SELF_LEADER`, `UNKNOWN_ID`, `INACTIVE_LEADER` o `NOT_NPD_LEADER`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			N° de empleado ya registrado (`EMPLOYEE_NUMBER_TAKEN`), con `existingResourceId` y \
			`existingResourceName`""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> register(@RequestBody RegisterResourceRequest request) {
		ResourceResponse resource = registrationService.register(new RegisterResourceCommand(request, currentUser.username()));
		URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
			.path("/{id}")
			.buildAndExpand(resource.id())
			.toUri();
		return ResponseEntity.created(location).body(resource);
	}

	/**
	 * Registers an NPD lead: only their employee record, marked as NPD lead, without project, lead,
	 * platform user or email (SCRUM-242). Only an Operations administrator can do it; the creation is
	 * audited with their username.
	 *
	 * @param request the lead's employee data
	 * @return 201 with the record and its location
	 */
	@PostMapping(path = "/npd-leads", version = "v1")
	@Operation(summary = "Registrar líder NPD", description = """
			Registra un líder NPD solo como empleado (HU-01 CA-16 a CA-20). Solo Operations administrator.

			- Se guarda marcado como líder NPD (`npdLead = true`), sin proyecto, sin líder propio y sin periodo de prueba, y se puede elegir de inmediato en `GET /api/v1/planner/resources/npd-leads`.
			- No se crea usuario ni contraseña y no se envía ningún correo.
			- Obligatorios: `employeeNumber`, `name`, `genderId`, `positionId`, `workModeId`, `hireDate` y `status` (`ACTIVO` o `LICENCIA`; `BAJA` da `UNKNOWN_VALUE`). `email` es opcional. Todos los errores de validación llegan juntos en `errors`.
			- Si el N° o el correo ya son de un empleado no se crea nada: 409 `NPD_LEAD_EMPLOYEE_EXISTS`.
			- La auditoría guarda quién, cuándo, los valores iniciales y la marca (`npdLead`).""")
	@ApiResponse(responseCode = "201", description = "Líder NPD registrado; `Location` apunta a su registro")
	@ApiResponse(responseCode = "400", description = "Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			El N° o el correo ya son de un empleado (`NPD_LEAD_EMPLOYEE_EXISTS`), con `existingResourceId`,`existingResourceName` y `reason`: `ALREADY_NPD_LEAD` (ya es líder NPD), `NOT_NPD_LEAD` (se puede marcar desde su registro) o `TERMINATED` (está de Baja). `EMPLOYEE_NUMBER_TAKEN` si alguien registró el mismo N° a la vez""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> registerNpdLead(@RequestBody RegisterNpdLeadRequest request) {
		ResourceResponse lead = npdLeadRegistration.register(new RegisterNpdLeadCommand(request, currentUser.username()));
		URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
			.path("/api/v1/planner/resources/{id}")
			.buildAndExpand(lead.id())
			.toUri();
		return ResponseEntity.created(location).body(lead);
	}

	/**
	 * The full record of a resource, to show it or to prefill the edit form.
	 *
	 * @param id employee id
	 * @return 200 with the record
	 */
	@GetMapping(path = "/{id}", version = "v1")
	@Operation(summary = "Ver recurso", description = """
			Registro completo de un recurso, con su situación calculada, los campos «No especificado» \
			por corregir (`fieldsToFix`) y la `version` que exigirá la edición. Todos los roles.""")
	@ApiResponse(responseCode = "200", description = "El recurso")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "No existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> get(@Parameter(description = "Id del recurso") @PathVariable long id) {
		return ResponseEntity.ok(queryService.get(id));
	}

	/**
	 * Edits the record of a resource. Only an Operations administrator can do it; every field that
	 * changes is audited with their username.
	 *
	 * @param id employee id
	 * @param request the whole record as it should be saved, with the version that was read
	 * @return 200 with the saved record and its new version
	 */
	@PutMapping(path = "/{id}", version = "v1")
	@Operation(summary = "Editar recurso", description = """
			Reemplaza el registro de un recurso por el que envía el formulario de edición (HU-02). Solo \
			Operations administrator.
			- Se envía el registro completo, con la `version` que devolvió `GET /planner/resources/{id}`. Si otra \
			persona lo guardó después, responde 409 `CONCURRENT_MODIFICATION` con `currentVersion`, \
			`updatedBy`, `updatedAt` y `updatedFields` (los campos que cambió, con los nombres de la \
			auditoría, por ejemplo `assignment.project`), y no se guarda nada: hay que recargar el registro.
			- Mismas reglas que el registro: obligatorios `name`, `positionId`, `status` (y los demás \
			marcados en el esquema); `leaderId` solo con proyecto; el rol en el cliente es opcional.
			- `leaderId` debe ser un líder NPD de `GET /api/v1/planner/resources/npd-leads` \
			(`NOT_NPD_LEADER`), también el líder actual: si ya no está marcado hay que elegir otro. El GET \
			lo indica con `assignment.leaderNpdLead = false`.
			- `npdLead` marca o desmarca «Es Líder NPD» (`null` lo deja como está). Marcar a alguien de \
			Baja da `TERMINATED_NPD_LEAD`. Desmarcar no cambia a sus colaboradores (`collaborators` del GET).
			- `assignment.endDate` no puede haber pasado, o va `indefinite = true`.
			- Una persona tiene un solo proyecto: otro `assignment.projectId` la mueve a ese proyecto. \
			`assignment = null` la deja «Sin proyecto».
			- Los valores «No especificado» del import (modalidad laboral, y cliente y proyecto, que \
			están inactivos) se rechazan hasta elegir el valor real; `fieldsToFix` del GET los indica.
			- Con `status = BAJA` son obligatorios `termination.date` (no antes de `hireDate`) y \
			`termination.reasonId`, y la persona sale de su proyecto aunque llegue `assignment`.
			- Un registro de Baja por «Cambio de rol» (su usuario dejó de ser líder NPD) conserva ese \
			motivo, que no se puede elegir a mano, y no puede volver a `ACTIVO` ni `LICENCIA` aquí \
			(`ROLE_CHANGE_TERMINATION` en `status`): vuelve al cambiar su rol a líder NPD en Usuarios.
			- Se guarda todo o nada. Cada campo que cambia queda en la auditoría (quién, cuándo, valor \
			anterior y nuevo); si no cambia nada, no se guarda nada y la `version` sigue igual.
			- Todos los errores de validación llegan juntos en `errors`.""")
	@ApiResponse(responseCode = "200", description = "Recurso guardado, con su nueva `version`")
	@ApiResponse(responseCode = "400", description = """
			Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`;
			el líder puede dar `SELF_LEADER`, `UNKNOWN_ID`, `INACTIVE_LEADER` o `NOT_NPD_LEADER`; \
			`status`, `ROLE_CHANGE_TERMINATION`; `npdLead`, `TERMINATED_NPD_LEAD`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "No existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			Otra persona guardó el registro después de leerlo (`CONCURRENT_MODIFICATION`, con \
			`currentVersion`, `updatedBy`, `updatedAt` y `updatedFields`), o el N° de empleado es de otro recurso \
			(`EMPLOYEE_NUMBER_TAKEN`, con `existingResourceId` y `existingResourceName`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> update(@Parameter(description = "Id del recurso") @PathVariable long id,
			@RequestBody UpdateResourceRequest request) {
		return ResponseEntity.ok(updateService.update(new UpdateResourceCommand(id, request, currentUser.username())));
	}

	/**
	 * Registers the departure of a resource from its detail ("Quitar del proyecto", HU-09): it goes on
	 * Baja and leaves its project. Only an Operations administrator can do it; every field that changes
	 * is audited with their username.
	 *
	 * @param id employee id
	 * @param request the version that was read and the termination date and reason
	 * @return 200 with the saved record and its new version
	 */
	@PostMapping(path = "/{id}/termination", version = "v1")
	@Operation(summary = "Registrar baja", description = """
			Pasa un recurso de Activo o Licencia a Baja con su fecha y motivo de desvinculación, y lo saca de su \
			proyecto (HU-09). Solo Operations administrator.
			- Se envía la `version` que devolvió `GET /planner/resources/{id}`. Si otra persona lo guardó después, \
			responde 409 `CONCURRENT_MODIFICATION`, como "Editar recurso".
			- Obligatorios `termination.date` (no antes de `hireDate`) y `termination.reasonId` (motivo activo de \
			`GET /planner/catalogs/termination-reasons`; «Cambio de rol» no se puede elegir).
			- Si ya está de Baja responde 409 `RESOURCE_TERMINATED`: su desvinculación se cambia en "Editar recurso".
			- Mismo resultado que editar el recurso a Baja: queda «Sin proyecto», sin líder NPD, rol, laptop, \
			contacto ni fecha final. Los colaboradores que lo tienen como líder NPD lo conservan.
			- Se guarda todo o nada, y cada campo que cambia queda en la auditoría.
			- Todos los errores de validación llegan juntos en `errors`.""")
	@ApiResponse(responseCode = "200", description = "Recurso de Baja, con su nueva `version`")
	@ApiResponse(responseCode = "400", description = """
			Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`): `version`, `termination.date` o \
			`termination.reasonId` (`REQUIRED`), fecha anterior al inicio de contrato (`DATE_BEFORE_HIRE`), motivo \
			desconocido (`UNKNOWN_ID`) o inactivo (`NOT_SPECIFIED_VALUE`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "No existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			Otra persona guardó el registro después de leerlo (`CONCURRENT_MODIFICATION`, con `currentVersion`, \
			`updatedBy`, `updatedAt` y `updatedFields`), o ya está de Baja (`RESOURCE_TERMINATED`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> terminate(@Parameter(description = "Id del recurso") @PathVariable long id,
			@RequestBody TerminateResourceRequest request) {
		TerminationRequest termination = request.termination();
		return ResponseEntity.ok(updateService.terminate(new TerminateResourceCommand(id, request.version(),
				termination == null ? null : termination.date(), termination == null ? null : termination.reasonId(),
				currentUser.username())));
	}

	/**
	 * Extends the expired end date of a resource from its detail ("Extender fecha final", HU-12): only
	 * its project end date changes, so it is Asignado again. Only an Operations administrator can do it;
	 * the change is audited with their username.
	 *
	 * @param id employee id
	 * @param request the version that was read and the new end date or "Indefinido"
	 * @return 200 with the saved record, its new version and situation
	 */
	@PostMapping(path = "/{id}/end-date-extension", version = "v1")
	@Operation(summary = "Extender fecha final", description = """
			Cambia la fecha final de un recurso «Pendiente de confirmación» (su fecha final ya pasó y nadie la \
			extendió) por una nueva o por indefinido (HU-12). Solo Operations administrator.
			- Se envía la `version` que devolvió `GET /planner/resources/{id}`. Si otra persona lo guardó después, \
			responde 409 `CONCURRENT_MODIFICATION`, como "Editar recurso".
			- Va `endDate` (no antes de hoy) o `indefinite = true`, uno de los dos.
			- Solo cambia la fecha final: proyecto, líder NPD, rol, contacto, laptop y estado quedan igual. La \
			respuesta trae `situation` «ASIGNADO».
			- Si no está «Pendiente de confirmación» (fecha aún vigente, indefinido, sin proyecto o de Baja) \
			responde 409 `NOT_PENDING_CONFIRMATION`: esa fecha se cambia en "Editar recurso".
			- El cambio queda en la auditoría (campo «Fecha final»).
			- Todos los errores de validación llegan juntos en `errors`.""")
	@ApiResponse(responseCode = "200", description = "Recurso con su nueva fecha final, «ASIGNADO» y su nueva `version`")
	@ApiResponse(responseCode = "400", description = """
			Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`): `version` o `endDate` sin \
			`indefinite` (`REQUIRED`), `endDate` junto con `indefinite` (`CONFLICTING_VALUES`) o anterior a hoy \
			(`DATE_IN_PAST`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "No existe (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "409", description = """
			Otra persona guardó el registro después de leerlo (`CONCURRENT_MODIFICATION`, con `currentVersion`, \
			`updatedBy`, `updatedAt` y `updatedFields`), o no está pendiente de confirmación \
			(`NOT_PENDING_CONFIRMATION`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "503", description = "La base de datos no respondió; no se guardó nada (`SERVICE_UNAVAILABLE`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ResourceResponse> extendEndDate(@Parameter(description = "Id del recurso") @PathVariable long id,
			@RequestBody ExtendEndDateRequest request) {
		return ResponseEntity.ok(updateService.extendEndDate(new ExtendEndDateCommand(id, request.version(),
				request.endDate(), Boolean.TRUE.equals(request.indefinite()), currentUser.username())));
	}

	/**
	 * The NPD leads that can be chosen in the "Líder NPD" selector.
	 *
	 * @return 200 with the leads
	 */
	@GetMapping(path = "/npd-leads", version = "v1")
	@Operation(summary = "Líderes NPD", description = """
			Empleados registrados como líderes NPD que no están de Baja, por nombre, como `{ id, name }`. \
			Incluye a los líderes que todavía no tienen colaboradores. Todos los roles.""")
	@ApiResponse(responseCode = "200", description = "Los líderes")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<ItemsResponse<IdName>> listNpdLeads() {
		return ResponseEntity.ok(queryService.findNpdLeads());
	}

}
