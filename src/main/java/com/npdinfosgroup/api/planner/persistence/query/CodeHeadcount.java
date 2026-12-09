package com.npdinfosgroup.api.planner.persistence.query;

/**
 * How many people are in a category identified by a code, such as an Estado or a situation (SCRUM-258).
 *
 * @param code category code, for example {@code ACTIVO} or {@code SIN_PROYECTO}
 * @param name category name from its catalog; for a situation, its code, because situations have no table
 * @param resources number of people
 */
public record CodeHeadcount(String code, String name, long resources) {
}
