package com.npdinfosgroup.api.planner.persistence.query;

/**
 * How many current collaborators have a role in the client (SCRUM-258).
 *
 * @param roleId client role id
 * @param roleName client role name
 * @param resources number of collaborators, Baja excluded
 */
public record RoleHeadcount(Long roleId, String roleName, long resources) {
}
