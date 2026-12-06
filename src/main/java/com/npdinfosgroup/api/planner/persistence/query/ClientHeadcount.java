package com.npdinfosgroup.api.planner.persistence.query;

/**
 * How many current collaborators a client has, counted on the client of their project (SCRUM-256).
 *
 * @param clientId client id
 * @param clientName client name
 * @param internal whether the client is internal work, such as NPD-ADMINISTRACION
 * @param resources number of collaborators, Baja excluded
 */
public record ClientHeadcount(Long clientId, String clientName, boolean internal, long resources) {
}
