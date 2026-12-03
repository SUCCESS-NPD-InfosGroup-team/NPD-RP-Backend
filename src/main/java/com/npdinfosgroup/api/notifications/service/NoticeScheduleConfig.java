package com.npdinfosgroup.api.notifications.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the schedule and the retry settings of the e-mail notices.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ NoticeScheduleProperties.class, NoticeDeliveryProperties.class })
class NoticeScheduleConfig {

}
