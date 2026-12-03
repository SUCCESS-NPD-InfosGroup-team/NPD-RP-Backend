package com.npdinfosgroup.api.planner.persistence.query;

/**
 * One group of the roster: its kind ({@code resource_v.roster_group}) and its project. The people without
 * a project are split in two groups with no project: «Sin proyecto» and the NPD leads (SCRUM-242).
 *
 * @param rosterGroup 0 = inactive project, 1 = without project, 2 = active project, 3 = NPD leads without project
 * @param projectId the project, or {@code null} for the groups without one
 */
public record RosterGroup(Integer rosterGroup, Long projectId) {
}
