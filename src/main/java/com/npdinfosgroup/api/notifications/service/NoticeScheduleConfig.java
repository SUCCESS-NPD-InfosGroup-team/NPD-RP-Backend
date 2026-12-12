package com.npdinfosgroup.api.notifications.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the settings of the e-mail notices: schedule, retries, links to the frontend and the
 * recipients of each notice.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ NoticeScheduleProperties.class, NoticeDeliveryProperties.class,
		NoticeLinkProperties.class, ClientContractEndProperties.class, ProbationEndProperties.class,
		AssignmentEndProperties.class })
class NoticeScheduleConfig {

}
