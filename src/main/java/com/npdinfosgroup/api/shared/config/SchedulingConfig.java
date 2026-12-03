package com.npdinfosgroup.api.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the {@code @Scheduled} jobs of the modules, such as the daily e-mail notices (SCRUM-27). They
 * run on Spring's single scheduler thread, so two jobs never run at the same time in one instance.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {

}
