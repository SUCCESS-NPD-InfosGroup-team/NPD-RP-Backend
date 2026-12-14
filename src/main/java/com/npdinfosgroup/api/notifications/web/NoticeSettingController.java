package com.npdinfosgroup.api.notifications.web;

import com.npdinfosgroup.api.notifications.dto.request.UpdateNoticeSettingCommand;
import com.npdinfosgroup.api.notifications.dto.request.UpdateNoticeSettingRequest;
import com.npdinfosgroup.api.notifications.dto.response.NoticePreviewResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingResponse;
import com.npdinfosgroup.api.notifications.dto.response.NoticeSettingsResponse;
import com.npdinfosgroup.api.notifications.service.NoticePreviewService;
import com.npdinfosgroup.api.notifications.service.NoticeSettingsEditService;
import com.npdinfosgroup.api.notifications.service.NoticeSettingsQueryService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The settings of the e-mail notices for the «Avisos» page ({@code docs/specs/SCRUM-59/design.md} Decision 4).
 * Only the Operations administrator can use it (spec CA-08).
 */
@RestController
@RequestMapping("/api/{version}/notifications/settings")
@Tag(name = "Avisos por correo", description = "Fechas de envío y lista de exclusión de cada aviso")
class NoticeSettingController {

	private static final String PROBLEM_JSON = "application/problem+json";

	private final NoticeSettingsQueryService queries;

	private final NoticeSettingsEditService editService;

	private final NoticePreviewService previews;

	private final CurrentUser currentUser;

	/**
	 * Creates the controller.
	 *
	 * @param queries reads the settings
	 * @param editService saves them
	 * @param previews builds the preview of a notice
	 * @param currentUser who makes the request, for the audit log
	 */
	NoticeSettingController(NoticeSettingsQueryService queries, NoticeSettingsEditService editService,
			NoticePreviewService previews, CurrentUser currentUser) {
		this.queries = queries;
		this.editService = editService;
		this.previews = previews;
		this.currentUser = currentUser;
	}

	/**
	 * The three notices, for the list of the page.
	 *
	 * @return 200 with the notices
	 */
	@GetMapping(version = "v1")
	@Operation(summary = "Avisos configurables", description = """
			Los tres avisos de HE-04, en el orden de la página: `client-contract-end` (fin de contrato de \
			cliente), `probation-end` (fin de probatoria) y `assignment-end` (fin de asignación). Cada uno trae \
			sus días de envío (`sendDays`, del primer aviso al último) y cuántas personas excluye.""")
	@ApiResponse(responseCode = "200", description = "Los avisos")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<NoticeSettingsResponse> list() {
		return ResponseEntity.ok(queries.list());
	}

	/**
	 * One notice with its fixed sender and recipients and its exclusion list.
	 *
	 * @param type the notice, for example {@code client-contract-end}
	 * @return 200 with the notice
	 */
	@GetMapping(path = "/{type}", version = "v1")
	@Operation(summary = "Configuración de un aviso", description = """
			Lo que muestra la página de un aviso: los días de envío, el remitente y los roles de \
			destinatarios (fijos, con cuántos usuarios ACTIVE tiene cada uno), los usuarios entre los que se \
			busca a quién excluir (`recipients`), la lista de exclusión y el último cambio.

			- `resendEveryDays`: solo en `probation-end`, cada cuántos días se reenvía mientras no haya \
			evaluación (fijo).
			- `cc`: null si el aviso no lleva copia.
			- `lastChange`: null si el aviso nunca se cambió.""")
	@ApiResponse(responseCode = "200", description = "El aviso")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "`type` no es uno de los tres avisos (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<NoticeSettingResponse> detail(@Parameter(description = "Aviso: `client-contract-end`, "
			+ "`probation-end` o `assignment-end`", example = "client-contract-end") @PathVariable String type) {
		return ResponseEntity.ok(queries.detail(type));
	}

	/**
	 * Saves the send days and the exclusion list of a notice.
	 *
	 * @param type the notice, for example {@code client-contract-end}
	 * @param request the new days and the excluded users
	 * @return 200 with the notice as saved
	 */
	@PutMapping(path = "/{type}", version = "v1")
	@Operation(summary = "Guardar un aviso", description = """
			Guarda los días de envío y la lista de exclusión de un aviso. El siguiente envío diario ya los \
			usa, sin un nuevo despliegue. El cambio queda en la auditoría: quién, cuándo, valor anterior y \
			nuevo de `sendDays` y de los excluidos.

			- `sendDays`: tantos días como avisos tiene (2 en `client-contract-end`, 1 en `probation-end`, \
			3 en `assignment-end`), cada uno un entero de 1 a 365 (de 1 a 89 en `probation-end`) y menor que \
			el anterior.
			- `excludedUserIds` reemplaza la lista. Un excluido nuevo debe estar en `recipients`; uno ya \
			excluido puede seguir aunque ya no tenga el rol.
			- Un aviso ya enviado para una fecha no se envía de nuevo porque cambien sus días.""")
	@ApiResponse(responseCode = "200", description = "El aviso guardado")
	@ApiResponse(responseCode = "400", description = """
			Uno o más campos inválidos (`VALIDATION_FAILED`, detalle en `errors`): `sendDays` \
			`INVALID_FORMAT` (cantidad de días), `sendDays[i]` `OUT_OF_RANGE` o `NOT_DESCENDING`, \
			`excludedUserIds` `UNKNOWN_ID` (con `userId`)""",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "`type` no es uno de los tres avisos (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<NoticeSettingResponse> update(@Parameter(description = "Aviso: `client-contract-end`, "
			+ "`probation-end` o `assignment-end`", example = "client-contract-end") @PathVariable String type,
			@RequestBody UpdateNoticeSettingRequest request) {
		return ResponseEntity
			.ok(editService.update(new UpdateNoticeSettingCommand(type, request, currentUser.username())));
	}

	/**
	 * The preview of a notice with real data.
	 *
	 * @param type the notice, for example {@code client-contract-end}
	 * @return 200 with the e-mail and its recipients
	 */
	@GetMapping(path = "/{type}/preview", version = "v1")
	@Operation(summary = "Vista previa de un aviso", description = """
			El correo que se enviaría con datos reales: el caso que termina más pronto en el próximo año \
			(proyecto, colaborador en probatoria sin evaluación, o cliente y fecha de fin de asignación), \
			como se vería el día de su primer aviso. No registra ni envía nada.

			- `to` y `cc`: los usuarios ACTIVE de los roles del aviso; `excluded` marca a los de la lista de \
			exclusión, que se muestran tachados.
			- `html`: el correo con el diseño compartido, para mostrarlo en un `iframe` aislado.
			- `available` es false, sin `subject` ni `html`, si nada de este aviso termina en el próximo año.""")
	@ApiResponse(responseCode = "200", description = "La vista previa")
	@ApiResponse(responseCode = "401", description = "Sin token o token inválido (`UNAUTHORIZED`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "403", description = "El rol no es Operations administrator (`FORBIDDEN`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(responseCode = "404", description = "`type` no es uno de los tres avisos (`NOT_FOUND`)",
			content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
	ResponseEntity<NoticePreviewResponse> preview(@Parameter(description = "Aviso: `client-contract-end`, "
			+ "`probation-end` o `assignment-end`", example = "client-contract-end") @PathVariable String type) {
		return ResponseEntity.ok(previews.preview(type));
	}

}
