package com.npdinfosgroup.api.notifications.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.AssignmentEndingResource;
import com.npdinfosgroup.api.planner.service.ResourceSearchService;
import com.npdinfosgroup.api.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/**
 * The assignment end reminder to Customer Success (HE-04-HU-03, {@code docs/specs/SCRUM-244/design.md}):
 * reminders 30, 15 and 7 days before each collaborator's end date in the project, one e-mail per client
 * and end date with a row per person.
 * <p>
 * As the SCRUM-27 rule contract asks, it returns for each client and date only the latest reminder
 * reached; the notice job skips what was already sent, so a reminder is never sent twice and a new end
 * date starts again at the first one.
 */
@Service
public class AssignmentEndRule implements NoticeRule {

	private static final Logger log = LoggerFactory.getLogger(AssignmentEndRule.class);

	/** The e-mails are in Spanish, whatever the server's locale. */
	private static final Locale SPANISH = Locale.forLanguageTag("es-CO");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private static final String KEYS = "notice.assignment-end.";

	private final ResourceSearchService resources;

	private final NoticeSettingsService settings;

	private final NoticeRecipients recipients;

	private final NoticeLinkProperties links;

	private final MessageSource messages;

	/**
	 * Creates the rule.
	 *
	 * @param resources gives the assignments that are ending
	 * @param settings the reminder days, changed from the «Avisos» page (SCRUM-59)
	 * @param recipients the platform users of each role
	 * @param links base URL of the frontend, for the «Ver arribos próximos» button
	 * @param messages texts of the e-mail, in {@code messages.properties}
	 */
	AssignmentEndRule(ResourceSearchService resources, NoticeSettingsService settings, NoticeRecipients recipients,
			NoticeLinkProperties links, MessageSource messages) {
		this.resources = resources;
		this.settings = settings;
		this.recipients = recipients;
		this.links = links;
		this.messages = messages;
	}

	/**
	 * The kind of notice of this rule.
	 *
	 * @return {@link NoticeType#ASSIGNMENT_END}
	 */
	@Override
	public NoticeType type() {
		return NoticeType.ASSIGNMENT_END;
	}

	/**
	 * One reminder per client and end date, for the assignments not on Baja, in an active project, ending
	 * between today and the first reminder day, both included (spec CA-01, CA-04, CA-05, CA-10, CA-13).
	 * A group whose reminder cannot be built is logged and skipped, so it never hides the others.
	 *
	 * @param today the day of the run, in the business time zone
	 * @return the reminders due that day, soonest end date first
	 */
	@Override
	public List<NoticeCandidate> dueOn(LocalDate today) {
		Map<GroupKey, List<AssignmentEndingResource>> groups = new LinkedHashMap<>();
		for (AssignmentEndingResource assignment : resources.assignmentsEndingBetween(today,
				today.plusDays(settings.sendDays(type()).getFirst()))) {
			groups.computeIfAbsent(new GroupKey(assignment.clientId(), assignment.endDate()), key -> new ArrayList<>())
				.add(assignment);
		}
		if (groups.isEmpty()) {
			return List.of();
		}
		List<String> customerSuccess = recipients.of(NoticeType.ASSIGNMENT_END, Role.CUSTOMER_SUCCESS);
		List<String> operations = customerSuccess.isEmpty() ? recipients.of(NoticeType.ASSIGNMENT_END, Role.OPERATIONS_ADMINISTRATOR) : List.of();
		List<NoticeCandidate> due = new ArrayList<>();
		for (Map.Entry<GroupKey, List<AssignmentEndingResource>> group : groups.entrySet()) {
			try {
				due.add(candidate(group.getKey(), group.getValue(), today, customerSuccess, operations));
			}
			catch (RuntimeException ex) {
				log.error("Assignment end reminder of client {} for {} could not be built", group.getKey().clientId(),
						group.getKey().endDate(), ex);
			}
		}
		return due;
	}

	/**
	 * The assignment end reminder of the client and end date that come soonest, built as on its first
	 * reminder.
	 *
	 * @param today the day of the request, in the business time zone
	 * @return the reminder, or empty when no assignment ends in the next year
	 */
	@Override
	public Optional<NoticeCandidate> preview(LocalDate today) {
		List<AssignmentEndingResource> ending = resources.assignmentsEndingBetween(today, today.plusDays(PREVIEW_DAYS));
		if (ending.isEmpty()) {
			return Optional.empty();
		}
		GroupKey key = new GroupKey(ending.getFirst().clientId(), ending.getFirst().endDate());
		List<AssignmentEndingResource> people = ending.stream()
			.filter(assignment -> new GroupKey(assignment.clientId(), assignment.endDate()).equals(key))
			.toList();
		List<String> customerSuccess = recipients.of(type(), Role.CUSTOMER_SUCCESS);
		return Optional.of(candidate(key, people,
				NoticeRule.firstNoticeDay(key.endDate(), settings.sendDays(type()).getFirst(), today), customerSuccess,
				customerSuccess.isEmpty() ? recipients.of(type(), Role.OPERATIONS_ADMINISTRATOR) : List.of()));
	}

	/**
	 * The reminder reached with some days left: how many reminder days are at or above it (design
	 * Decision 2). With the defaults, 1 from 30 to 16 days, 2 from 15 to 8 and 3 from 7 to the end date.
	 *
	 * @param daysLeft calendar days from the day of the run to the end date, not negative
	 * @return the step, from 1
	 */
	int stepFor(long daysLeft) {
		return (int) Math.max(1, settings.sendDays(type()).stream().filter(day -> daysLeft <= day).count());
	}

	private NoticeCandidate candidate(GroupKey key, List<AssignmentEndingResource> people, LocalDate today,
			List<String> customerSuccess, List<String> operations) {
		long daysLeft = ChronoUnit.DAYS.between(today, key.endDate());
		String days = days(daysLeft);
		String endDate = DATE.format(key.endDate());
		String clientName = people.getFirst().clientName();
		String subject = text("subject", clientName, endDate, days);
		List<String> to = customerSuccess;
		if (to.isEmpty()) {
			// SCRUM-313 CA-05: Operations still gets it, marked, and the missing users show in the log
			log.warn("No active Customer Success user: assignment end reminder of client {} goes to Operations only",
					key.clientId());
			to = operations;
			subject = text("subject.no-recipient", subject);
		}
		if (to.isEmpty()) {
			// SCRUM-313 CA-06: recorded anyway, its delivery fails with the reason
			log.warn("No active Operations user either: assignment end reminder of client {} has no recipient",
					key.clientId());
		}
		List<List<String>> rows = people.stream()
			.sorted((a, b) -> a.projectName().equals(b.projectName()) ? a.fullName().compareTo(b.fullName())
					: a.projectName().compareTo(b.projectName()))
			.map(person -> List.of(person.fullName(), orNone(person.employeeCode()), person.projectName(),
					orNone(person.leaderName()), endDate, days))
			.toList();
		Optional<String> url = links.arrivalsUrl();
		NoticeContent content = new NoticeContent(text("title"), text("intro", clientName, endDate, days),
				List.of(text("column.employee"), text("column.code"), text("column.project"), text("column.lead"),
						text("column.end"), text("column.days")),
				rows, url.map(link -> text("action")).orElse(null), url.orElse(null));
		return new NoticeCandidate("client:" + key.clientId(), key.endDate(), stepFor(daysLeft), to, List.of(), subject,
				content, List.of());
	}

	/** «hoy», «1 día» or «N días». */
	private String days(long daysLeft) {
		if (daysLeft == 0) {
			return text("days.today");
		}
		return daysLeft == 1 ? text("days.one") : text("days", Long.toString(daysLeft));
	}

	/** A missing value of the table, shown as «—». */
	private String orNone(String value) {
		return value == null || value.isBlank() ? text("none") : value;
	}

	private String text(String key, Object... args) {
		return messages.getMessage(KEYS + key, args, SPANISH);
	}

	/** One reminder: a client and an end date (spec CA-10). */
	private record GroupKey(long clientId, LocalDate endDate) {
	}

}
