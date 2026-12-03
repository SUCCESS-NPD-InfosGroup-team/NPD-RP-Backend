package com.npdinfosgroup.api.notifications.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.Test;

/** The failure keeps its reason and tells whether retrying can work (SCRUM-28 spec CA-03). */
class EmailDeliveryExceptionTest {

	/** A temporary failure can be retried; a permanent one cannot. */
	@Test
	void keepsTheReasonAndWhetherItIsRetryable() {
		IOException cause = new IOException("Connection refused");
		EmailDeliveryException temporary = new EmailDeliveryException("Mail service not available", true, cause);

		assertThat(temporary).hasMessage("Mail service not available").hasCause(cause);
		assertThat(temporary.retryable()).isTrue();
		assertThat(new EmailDeliveryException("Invalid address", false, null).retryable()).isFalse();
	}

}
