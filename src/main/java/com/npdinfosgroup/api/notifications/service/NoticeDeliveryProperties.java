package com.npdinfosgroup.api.notifications.service;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How the notices that could not be sent are retried ({@code app.notifications.*},
 * {@code docs/specs/SCRUM-27/design.md} Decision 4). Same prefix as {@link NoticeScheduleProperties}, kept
 * apart so the schedule the status bar reads does not change.
 *
 * @param retryDelay time between two retries of the pending notices
 * @param maxAttempts attempts of a notice before it is marked failed
 */
@Validated
@ConfigurationProperties("app.notifications")
public record NoticeDeliveryProperties(@NotNull Duration retryDelay, @Min(1) int maxAttempts) {

}
