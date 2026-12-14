package com.npdinfosgroup.api.notifications.persistence.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "notice")
@Getter
@Setter
public class Notice {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private NoticeType type;

	@Column(name = "subject_key", nullable = false, length = 80)
	private String subjectKey;

	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	@Column(nullable = false)
	private Integer step;

	@Column(nullable = false, columnDefinition = "text")
	private String recipients;

	@Column(columnDefinition = "text")
	private String cc;

	@Column(nullable = false, length = 200)
	private String subject;

	@Column(nullable = false, columnDefinition = "text")
	private String html;

	@Column(name = "text_body", nullable = false, columnDefinition = "text")
	private String textBody;

	@Column(length = 500)
	private String attachments;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private NoticeStatus status;

	@Column(nullable = false)
	private Integer attempts;

	@Column(name = "last_error", length = 500)
	private String lastError;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "sent_at")
	private Instant sentAt;

	@Version
	@Column(nullable = false)
	private Integer version;

}
