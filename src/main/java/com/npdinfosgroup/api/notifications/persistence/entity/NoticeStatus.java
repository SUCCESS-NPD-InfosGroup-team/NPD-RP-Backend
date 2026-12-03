package com.npdinfosgroup.api.notifications.persistence.entity;

/**
 * Delivery state of a notice (SCRUM-27 design, Decision 4).
 */
public enum NoticeStatus {

	/** Recorded and not sent yet, or its last attempt failed and it will be retried. */
	PENDING,

	/** Accepted by the mail provider. */
	SENT,

	/** It can never be sent (invalid address, rejected credentials or attempts used up). */
	FAILED

}
