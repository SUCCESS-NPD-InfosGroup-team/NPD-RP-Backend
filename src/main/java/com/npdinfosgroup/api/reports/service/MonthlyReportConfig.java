package com.npdinfosgroup.api.reports.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the settings of the monthly report.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MonthlyReportProperties.class)
class MonthlyReportConfig {

}
