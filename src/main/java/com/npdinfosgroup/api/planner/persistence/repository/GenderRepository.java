package com.npdinfosgroup.api.planner.persistence.repository;

import java.util.List;

import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.Gender;
import com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Genders of the employees.
 */
public interface GenderRepository extends CatalogEntityRepository<Gender, Short> {

	@Override
	default Catalog catalog() {
		return Catalog.GENDERS;
	}

	/**
	 * How many employees each active gender has, except those with a status, for the «Distribución por
	 * género» chart of the Tablero (SCRUM-110). It starts from the catalog, so a gender with nobody is a 0
	 * and not a missing row.
	 *
	 * @param excludedStatus status code of the employees left out (Baja)
	 * @return one row per active gender, in the order they were seeded (F, M)
	 */
	@Query("""
			SELECT new com.npdinfosgroup.api.planner.persistence.query.CodeHeadcount(g.code, g.name,
			       (SELECT count(e) FROM Employee e JOIN e.status s
			        WHERE e.genderId = g.id AND s.code <> :excludedStatus))
			FROM Gender g
			WHERE g.active = true
			ORDER BY g.id""")
	List<CodeHeadcount> activeHeadcounts(@Param("excludedStatus") String excludedStatus);

}
