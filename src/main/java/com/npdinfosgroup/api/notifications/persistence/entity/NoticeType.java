package com.npdinfosgroup.api.notifications.persistence.entity;

/**
 * Kind of e-mail notice of HE-04, one per notice story (SCRUM-27 design, rule contract).
 */
public enum NoticeType {

	/** HU-01 (SCRUM-194): a project's client contract ends, to Sales. */
	CLIENT_CONTRACT_END,

	/** HU-02 (SCRUM-243): a collaborator's probation period ends, to Operations. */
	PROBATION_END,

	/** HU-03 (SCRUM-244): an assignment ends, to Customer Success. */
	ASSIGNMENT_END

}
