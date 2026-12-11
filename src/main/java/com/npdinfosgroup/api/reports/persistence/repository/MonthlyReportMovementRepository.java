package com.npdinfosgroup.api.reports.persistence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMovement;

/**
 * The hires and departures of each monthly report, the rows of its table.
 */
public interface MonthlyReportMovementRepository extends JpaRepository<MonthlyReportMovement, Long> {

	/**
	 * A page of the movements of a report, in the order the pageable gives.
	 *
	 * @param reportId the report
	 * @param pageable page, size and order
	 * @return the page
	 */
	Page<MonthlyReportMovement> findByReportId(Long reportId, Pageable pageable);

	/**
	 * Removes the movements of a report before it is generated again.
	 *
	 * @param reportId the report
	 * @return how many rows were deleted
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM MonthlyReportMovement m WHERE m.reportId = :reportId")
	int deleteByReportId(@Param("reportId") Long reportId);

}
