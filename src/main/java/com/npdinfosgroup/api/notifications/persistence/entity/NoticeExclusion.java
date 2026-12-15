package com.npdinfosgroup.api.notifications.persistence.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "notice_exclusion")
@Getter
@Setter
public class NoticeExclusion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "notice_setting_id", nullable = false, updatable = false)
	private Long noticeSettingId;

	@Column(name = "app_user_id", nullable = false, updatable = false)
	private Long appUserId;

	@Column(name = "excluded_by", nullable = false, length = 150, updatable = false)
	private String excludedBy;

	@Column(name = "excluded_at", nullable = false, updatable = false)
	private Instant excludedAt;

}
