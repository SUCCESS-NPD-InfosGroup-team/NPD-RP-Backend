package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.npdinfosgroup.api.TestSecurityConfiguration;
import com.npdinfosgroup.api.TestcontainersConfiguration;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeSetting;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.notifications.persistence.repository.NoticeSettingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * The send days of the notices against a real PostgreSQL (SCRUM-59 design, Decision 1): the migration seeds
 * the values of before, and a change is read by the next call, without a restart.
 */
@SpringBootTest
@Import({ TestcontainersConfiguration.class, TestSecurityConfiguration.class })
class NoticeSettingsServiceTest {

	@Autowired
	private NoticeSettingsService service;

	@Autowired
	private NoticeSettingRepository settings;

	@Autowired
	private AssignmentEndRule assignmentEnd;

	/** Every notice type has its row, with the days the application settings had until now. */
	@Test
	void seedsTheDaysOfBefore() {
		assertThat(service.sendDays(NoticeType.CLIENT_CONTRACT_END)).containsExactly(30, 15);
		assertThat(service.sendDays(NoticeType.PROBATION_END)).containsExactly(15);
		assertThat(service.sendDays(NoticeType.ASSIGNMENT_END)).containsExactly(30, 15, 7);
	}

	/** A change of the days is used by the rule on its next call (spec CA-01). */
	@Test
	void usesAChangeWithoutARestart() {
		NoticeSetting setting = settings.findByType(NoticeType.ASSIGNMENT_END).orElseThrow();
		try {
			setting.setSendDays(List.of(20, 10, 5));
			settings.saveAndFlush(setting);

			assertThat(service.sendDays(NoticeType.ASSIGNMENT_END)).containsExactly(20, 10, 5);
			assertThat(assignmentEnd.stepFor(25)).isEqualTo(1);
			assertThat(assignmentEnd.stepFor(20)).isEqualTo(1);
			assertThat(assignmentEnd.stepFor(10)).isEqualTo(2);
			assertThat(assignmentEnd.stepFor(5)).isEqualTo(3);
		}
		finally {
			setting.setSendDays(List.of(30, 15, 7));
			settings.saveAndFlush(setting);
		}
	}

}
