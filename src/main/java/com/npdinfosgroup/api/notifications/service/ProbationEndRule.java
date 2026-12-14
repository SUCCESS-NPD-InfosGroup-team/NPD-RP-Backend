package com.npdinfosgroup.api.notifications.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.npdinfosgroup.api.history.service.TimelineQueryService;
import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.ProbationEndingResource;
import com.npdinfosgroup.api.planner.service.ResourceSearchService;
import com.npdinfosgroup.api.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/**
 * The probation end notice to Operations (HE-04-HU-02, {@code docs/specs/SCRUM-243/design.md}): for each
 * collaborator on probation and not on Baja, a notice 15 days before day 90, resent every 7 days (8 and 1
 * days before) until the probation evaluation is logged, with the evaluation form attached.
 * <p>
 * It goes to Operations only (T-21: NPD leads get no e-mails) and names the NPD lead, so Operations knows
 * whom to ask for the evaluation. As the SCRUM-27 rule contract asks, it returns only the latest step
 * reached for each person; the notice job skips what was already sent.
 */
@Service
public class ProbationEndRule implements NoticeRule {

	private static final Logger log = LoggerFactory.getLogger(ProbationEndRule.class);

	/** The e-mails are in Spanish, whatever the server's locale. */
	private static final Locale SPANISH = Locale.forLanguageTag("es-CO");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private static final String KEYS = "notice.probation-end.";

	private final ResourceSearchService resources;

	private final TimelineQueryService timeline;

	private final ProbationEndProperties properties;

	private final NoticeSettingsService settings;

	private final NoticeRecipients recipients;

	private final NoticeLinkProperties links;

	private final MessageSource messages;

	/**
	 * Creates the rule.
	 *
	 * @param resources gives the people whose probation is ending
	 * @param timeline tells who already has the probation evaluation logged
	 * @param properties resend interval and form
	 * @param settings the days of the first notice, changed from the «Avisos» page (SCRUM-59)
	 * @param recipients the platform users of each role
	 * @param links base URL of the frontend, for the «Registrar evaluación» button
	 * @param messages texts of the e-mail, in {@code messages.properties}
	 */
	ProbationEndRule(ResourceSearchService resources, TimelineQueryService timeline, ProbationEndProperties properties,
			NoticeSettingsService settings, NoticeRecipients recipients, NoticeLinkProperties links, MessageSource messages) {
		this.resources = resources;
		this.timeline = timeline;
		this.properties = properties;
		this.settings = settings;
		this.recipients = recipients;
		this.links = links;
		this.messages = messages;
	}

	/**
	 * The kind of notice of this rule.
	 *
	 * @return {@link NoticeType#PROBATION_END}
	 */
	@Override
	public NoticeType type() {
		return NoticeType.PROBATION_END;
	}

	/**
	 * One notice per collaborator on probation, not on Baja, whose day 90 is between today and the first
	 * threshold, both included, and whose probation evaluation is not logged yet (spec CA-01, CA-03,
	 * CA-05, CA-13). A person whose notice cannot be built is logged and skipped, so they never hide the
	 * others.
	 *
	 * @param today the day of the run, in the business time zone
	 * @return the notices due that day, soonest day 90 first
	 */
	@Override
	public List<NoticeCandidate> dueOn(LocalDate today) {
		List<ProbationEndingResource> people = resources.probationEndingBetween(today,
				today.plusDays(firstNoticeDays()));
		if (people.isEmpty()) {
			return List.of();
		}
		Set<Long> evaluated = timeline.withProbationEvaluation(people.stream().map(ProbationEndingResource::id).toList());
		List<String> operations = recipients.of(NoticeType.PROBATION_END, Role.OPERATIONS_ADMINISTRATOR);
		if (operations.isEmpty()) {
			// SCRUM-313 CA-06: recorded anyway, their delivery fails with the reason
			log.warn("No active Operations user: the probation end notices of {} have no recipient", today);
		}
		List<NoticeCandidate> due = new ArrayList<>();
		for (ProbationEndingResource person : people) {
			if (evaluated.contains(person.id())) {
				continue;
			}
			try {
				due.add(candidate(person, today, operations));
			}
			catch (RuntimeException ex) {
				log.error("Probation end notice of employee {} could not be built", person.id(), ex);
			}
		}
		return due;
	}

	/**
	 * The probation end notice of the person whose period ends soonest without an evaluation, built as on
	 * its first notice.
	 *
	 * @param today the day of the request, in the business time zone
	 * @return the notice, or empty when no period ends in the next year
	 */
	@Override
	public Optional<NoticeCandidate> preview(LocalDate today) {
		List<ProbationEndingResource> people = resources.probationEndingBetween(today, today.plusDays(PREVIEW_DAYS));
		Set<Long> evaluated = timeline.withProbationEvaluation(people.stream().map(ProbationEndingResource::id).toList());
		return people.stream()
			.filter(person -> !evaluated.contains(person.id()))
			.findFirst()
			.map(person -> candidate(person,
					NoticeRule.firstNoticeDay(person.probationEndDate(), firstNoticeDays(), today),
					recipients.of(type(), Role.OPERATIONS_ADMINISTRATOR)));
	}

	/**
	 * The step reached with some days left: one more every {@code resendEveryDays} after the first notice
	 * (design Decision 3). With the defaults, 1 from 15 to 9 days, 2 from 8 to 2 and 3 from 1 to day 90.
	 *
	 * @param daysLeft calendar days from the day of the run to day 90, between 0 and the first threshold
	 * @return the step, from 1
	 */
	int stepFor(long daysLeft) {
		int firstNoticeDays = firstNoticeDays();
		long elapsed = firstNoticeDays - Math.max(0, Math.min(daysLeft, firstNoticeDays));
		return 1 + (int) (elapsed / properties.resendEveryDays());
	}

	private NoticeCandidate candidate(ProbationEndingResource person, LocalDate today, List<String> operations) {
		long daysLeft = ChronoUnit.DAYS.between(today, person.probationEndDate());
		String days = days(daysLeft);
		String endDate = DATE.format(person.probationEndDate());
		boolean hasLead = person.leaderName() != null && !person.leaderName().isBlank();
		String subject = text("subject", person.fullName(), days);
		String intro;
		if (hasLead) {
			intro = text("intro", person.fullName(), endDate, days, person.leaderName());
		}
		else {
			// Spec CA-04: still sent, and both the subject and the e-mail say there is no lead
			subject = text("subject.no-lead", subject);
			intro = text("intro.no-lead", person.fullName(), endDate, days);
		}
		Optional<String> url = links.historyUrl(person.id());
		NoticeContent content = new NoticeContent(text("title"), intro,
				List.of(text("column.employee"), text("column.code"), text("column.client"), text("column.project"),
						text("column.lead"), text("column.end"), text("column.days")),
				List.of(List.of(person.fullName(), orNone(person.employeeCode()), orNone(person.clientName()),
						orNone(person.projectName()), orNone(person.leaderName()), endDate, days)),
				url.map(link -> text("action")).orElse(null), url.orElse(null));
		return new NoticeCandidate("employee:" + person.id(), person.probationEndDate(), stepFor(daysLeft),
				operations, List.of(), subject, content, List.of(properties.form()));
	}

	/** «hoy», «1 día» or «N días». */
	private String days(long daysLeft) {
		if (daysLeft == 0) {
			return text("days.today");
		}
		return daysLeft == 1 ? text("days.one") : text("days", Long.toString(daysLeft));
	}

	/** A missing value of the table, shown as «—». */
	private int firstNoticeDays() {
		return settings.sendDays(type()).getFirst();
	}

	private String orNone(String value) {
		return value == null || value.isBlank() ? text("none") : value;
	}

	private String text(String key, Object... args) {
		return messages.getMessage(KEYS + key, args, SPANISH);
	}

}
