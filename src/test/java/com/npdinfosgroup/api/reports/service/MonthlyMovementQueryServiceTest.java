package com.npdinfosgroup.api.reports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.npdinfosgroup.api.reports.dto.response.MonthlyMovementResponse;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReport;
import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;
import com.npdinfosgroup.api.reports.persistence.entity.MovementReason;
import com.npdinfosgroup.api.reports.persistence.entity.MovementType;
import com.npdinfosgroup.api.reports.persistence.repository.MonthlyReportMovementRepository;
import com.npdinfosgroup.api.shared.dto.PageResponse;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * The movements table of a generated month (SCRUM-265 design, API 3) without a database: the page and the
 * labels of the reasons, a Baja with its termination reason.
 */
class MonthlyMovementQueryServiceTest {

	private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

	private final MonthlyReportQueryService reports = mock();

	private final MonthlyReportMovementRepository movements = mock();

	private final StaticMessageSource messages = new StaticMessageSource();

	private final MonthlyMovementQueryService service = new MonthlyMovementQueryService(reports, movements, messages);

	/** December's rows with their labels and what the table shows of each person. */
	@Test
	void readsTheMovements() {
		MonthlyReport report = new MonthlyReport();
		report.setId(12L);
		when(reports.generatedReport(DECEMBER)).thenReturn(report);
		messages.addMessage("report.movement.reason.REMOVED_FROM_PROJECT", LocaleContextHolder.getLocale(),
				"Quitado del proyecto");
		messages.addMessage("report.movement.reason.TERMINATED.withReason", LocaleContextHolder.getLocale(),
				"Estado Baja · {0}");
		MonthlyReportMovement removal = movement(MovementReason.REMOVED_FROM_PROJECT, null);
		MonthlyReportMovement baja = movement(MovementReason.TERMINATED, "Renuncia voluntaria");
		when(movements.findByReportId(eq(12L), any())).thenAnswer(call -> new PageImpl<>(List.of(removal, baja),
				call.getArgument(1), 2));

		PageResponse<MonthlyMovementResponse> page = service.movements(DECEMBER, PageRequest.of(0, 25));

		assertThat(page.page().totalElements()).isEqualTo(2);
		assertThat(page.page().size()).isEqualTo(25);
		assertThat(page.items()).extracting(item -> item.reason().label())
			.containsExactly("Quitado del proyecto", "Estado Baja · Renuncia voluntaria");
		assertThat(page.items().getFirst()).satisfies(item -> {
			assertThat(item.type()).isEqualTo("DEPARTURE");
			assertThat(item.reason().code()).isEqualTo("REMOVED_FROM_PROJECT");
			assertThat(item.date()).isEqualTo(LocalDate.of(2026, 12, 11));
			assertThat(item.employee().employeeNumber()).isEqualTo("902");
			assertThat(item.employee().name()).isEqualTo("Martín Solano");
			assertThat(item.client()).isEqualTo("TIGO");
			assertThat(item.project()).isEqualTo("Tigo");
			assertThat(item.npdLead()).isEqualTo("Abdiel Pinzón");
		});
	}

	private static MonthlyReportMovement movement(MovementReason reason, String terminationReason) {
		MonthlyReportMovement row = new MonthlyReportMovement();
		row.setType(MovementType.DEPARTURE);
		row.setReason(reason);
		row.setTerminationReason(terminationReason);
		row.setMovementDate(LocalDate.of(2026, 12, 11));
		row.setEmployeeId(902L);
		row.setEmployeeNumber("902");
		row.setFullName("Martín Solano");
		row.setClientName("TIGO");
		row.setProjectName("Tigo");
		row.setNpdLeadName("Abdiel Pinzón");
		return row;
	}

}
