package com.npdinfosgroup.api.planner.dto.response;

import java.time.LocalDate;

public record RosterPerson(long id, String employeeNumber, String name, String client, String project,
		String npdLeadName, LocalDate assignmentStart, boolean npdLead) {
}
