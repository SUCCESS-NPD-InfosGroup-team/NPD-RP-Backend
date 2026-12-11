package com.npdinfosgroup.api.reports.service;

import java.time.YearMonth;

import com.npdinfosgroup.api.reports.dto.response.MonthlyMovementResponse;
import com.npdinfosgroup.api.reports.dto.response.MovementEmployeeResponse;
import com.npdinfosgroup.api.reports.dto.response.MovementReasonResponse;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.shared.dto.PageInfo;
import com.npdinfosgroup.api.shared.dto.PageResponse;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the «Movimientos del mes» table of the monthly report ({@code docs/specs/SCRUM-265/design.md}, API 3):
 * the hires and departures of a generated month, with the label of their reason.
 */
@Service
public class MonthlyMovementQueryService {

	/** Order of the table: by date, then name; the id keeps the pages stable. */
	private static final Sort ORDER = Sort.by("movementDate", "fullName", "id");

	private final MonthlyReportQueryService reports;

	private final MonthlyReportMovementRepository movements;

	private final MessageSource messages;

	/**
	 * Creates the service.
	 *
	 * @param reports finds the generated report of a month
	 * @param movements the movements of each report
	 * @param messages labels of the reasons
	 */
	MonthlyMovementQueryService(MonthlyReportQueryService reports, MonthlyReportMovementRepository movements,
			MessageSource messages) {
		this.reports = reports;
		this.movements = movements;
		this.messages = messages;
	}

	/**
	 * A page of the movements of a generated month (spec CA-05), by date, then name.
	 *
	 * @param month the month
	 * @param pageable page number and size (25 by default, at most 100); its sort is ignored
	 * @return the movements
	 * @throws com.npdinfosgroup.api.shared.exception.NotFoundException if the month is out of range or not
	 *         generated
	 */
	@Transactional(readOnly = true)
	public PageResponse<MonthlyMovementResponse> movements(YearMonth month, Pageable pageable) {
		Long reportId = reports.generatedReport(month).getId();
		Page<MonthlyReportMovement> page = movements.findByReportId(reportId,
				PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), ORDER));
		return new PageResponse<>(page.getContent().stream().map(this::toResponse).toList(),
				new PageInfo(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
	}

	private MonthlyMovementResponse toResponse(MonthlyReportMovement row) {
		return new MonthlyMovementResponse(row.getMovementDate(), row.getType().name(),
				new MovementReasonResponse(row.getReason().name(), label(row)),
				new MovementEmployeeResponse(row.getEmployeeId(), row.getEmployeeNumber(), row.getFullName()),
				row.getClientName(), row.getProjectName(), row.getNpdLeadName());
	}

	/** «Estado Baja · Renuncia voluntaria» for a Baja with its reason; the plain reason otherwise. */
	private String label(MonthlyReportMovement row) {
		String key = "report.movement.reason." + row.getReason().name();
		boolean withReason = row.getReason() == MovementReason.TERMINATED && row.getTerminationReason() != null;
		return messages.getMessage(withReason ? key + ".withReason" : key,
				withReason ? new Object[] { row.getTerminationReason() } : null, LocaleContextHolder.getLocale());
	}

}
