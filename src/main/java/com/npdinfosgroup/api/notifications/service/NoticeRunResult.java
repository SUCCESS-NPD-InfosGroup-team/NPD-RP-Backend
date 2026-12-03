package com.npdinfosgroup.api.notifications.service;

/**
 * What a run of the notices did: how many notices it recorded and how their first delivery went.
 *
 * @param recorded notices recorded in the log by this run
 * @param sent of them, accepted by the mail provider
 * @param pending of them, to be retried after a temporary failure
 * @param failed of them, that can never be sent
 */
public record NoticeRunResult(int recorded, int sent, int pending, int failed) {

	/** A run that did nothing: the day was already claimed or nothing was due. */
	static final NoticeRunResult NOTHING = new NoticeRunResult(0, 0, 0, 0);

}
