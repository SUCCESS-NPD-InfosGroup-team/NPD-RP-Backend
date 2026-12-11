package com.npdinfosgroup.api.reports.persistence.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.npdinfosgroup.api.reports.persistence.entity.MonthlyReportMember;

/**
 * The collaborators each monthly report counted.
 */
public interface MonthlyReportMemberRepository extends JpaRepository<MonthlyReportMember, Long> {

	/**
	 * Who a report counted, to find the hires of the next one.
	 *
	 * @param reportId the report
	 * @return the employee ids
	 */
	@Query("SELECT m.employeeId FROM MonthlyReportMember m WHERE m.reportId = :reportId")
	List<Long> findEmployeeIds(@Param("reportId") Long reportId);

	/**
	 * Removes the list of a report before it is generated again.
	 *
	 * @param reportId the report
	 * @return how many rows were deleted
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM MonthlyReportMember m WHERE m.reportId = :reportId")
	int deleteByReportId(@Param("reportId") Long reportId);

}
