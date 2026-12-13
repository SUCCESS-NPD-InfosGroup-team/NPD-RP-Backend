package com.npdinfosgroup.api.reports.service;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.npdinfosgroup.api.history.service.AuditService;
import com.npdinfosgroup.api.reports.dto.request.MonthlyReportDownloadRequest;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.shared.exception.FieldErrorCode;
import com.npdinfosgroup.api.shared.exception.FieldProblem;
import com.npdinfosgroup.api.shared.exception.NotFoundException;
import com.npdinfosgroup.api.shared.exception.ValidationException;
import com.npdinfosgroup.api.shared.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records the downloads of a monthly report in the audit log (SCRUM-105, CA-03): who, when, which month and in
 * which format. The file itself is built by the screen from the same data it shows (CA-02).
 */
@Service
public class MonthlyReportDownloadService {

	/** Audited table of the downloads. */
	static final String ENTITY_TYPE = "monthly_report";

	/** The formats the screen offers (CA-01). */
	static final Set<String> FORMATS = Set.of("XLSX", "PDF");

	private static final String MESSAGE_SCOPE = "monthlyReportDownload";

	private final MonthlyReportQueryService queries;

	private final AuditService audit;

	private final CurrentUser currentUser;

	/**
	 * Creates the service.
	 *
	 * @param queries finds the generated month
	 * @param audit writes the audit rows
	 * @param currentUser who is downloading
	 */
	MonthlyReportDownloadService(MonthlyReportQueryService queries, AuditService audit, CurrentUser currentUser) {
		this.queries = queries;
		this.audit = audit;
		this.currentUser = currentUser;
	}

	/**
	 * Records that the current user downloaded a generated month in a format.
	 *
	 * @param month the month
	 * @param request the format
	 * @throws ValidationException if the format is missing or is not {@code XLSX} or {@code PDF}
	 * @throws NotFoundException if the month is out of range or not generated
	 */
	@Transactional
	public void record(YearMonth month, MonthlyReportDownloadRequest request) {
		String format = request == null ? null : request.format();
		if (format == null || format.isBlank()) {
			throw new ValidationException(MESSAGE_SCOPE, List.of(FieldProblem.of("format", FieldErrorCode.REQUIRED)));
		}
		if (!FORMATS.contains(format)) {
			throw new ValidationException(MESSAGE_SCOPE,
					List.of(FieldProblem.of("format", FieldErrorCode.UNKNOWN_VALUE)));
		}
		MonthlyReport report = queries.generatedReport(month);
		Map<String, String> details = new LinkedHashMap<>();
		details.put("period", month.toString());
		details.put("format", format);
		audit.recordDownload(ENTITY_TYPE, report.getId(), details, currentUser.username());
	}

}
