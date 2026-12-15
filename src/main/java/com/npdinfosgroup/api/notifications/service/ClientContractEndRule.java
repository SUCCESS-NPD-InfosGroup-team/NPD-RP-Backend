package com.npdinfosgroup.api.notifications.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.persistence.entity.NoticeType;
import com.npdinfosgroup.api.planner.dto.response.ContractEndingProject;
import com.npdinfosgroup.api.planner.service.ProjectQueryService;
import com.npdinfosgroup.api.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/**
 * The client contract end notice to Customer Success (the Sales of HU-01), with Operations in copy
 * (HE-04-HU-01, {@code docs/specs/SCRUM-194/design.md}, recipients by role in {@code docs/specs/SCRUM-313}): two notices per contract end date of each active project, at
 * 30 and at 15 calendar days.
 * <p>
 * As the SCRUM-27 rule contract asks, it returns for each project only the latest step already reached;
 * the notice job skips what was already sent, so a step is never sent twice and a new end date starts
 * again at step 1.
 */
@Service
public class ClientContractEndRule implements NoticeRule {

	private static final Logger log = LoggerFactory.getLogger(ClientContractEndRule.class);

	/** Step of the first notice (30 days) and of the reminder (15 days) for one end date. */
	static final int FIRST_STEP = 1;

	static final int SECOND_STEP = 2;

	/** The e-mails are in Spanish, whatever the server's locale. */
	private static final Locale SPANISH = Locale.forLanguageTag("es-CO");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private static final String KEYS = "notice.client-contract-end.";

	private final ProjectQueryService projects;

	private final NoticeSettingsService settings;

	private final NoticeRecipients recipients;

	private final NoticeLinkProperties links;

	private final MessageSource messages;

	/**
	 * Creates the rule.
	 *
	 * @param projects gives the projects whose client contract is ending
	 * @param settings the send days, changed from the «Avisos» page (SCRUM-59)
	 * @param recipients the platform users of each role
	 * @param links base URL of the frontend, for the "Ver proyecto" button
	 * @param messages texts of the e-mail, in {@code messages.properties}
	 */
	ClientContractEndRule(ProjectQueryService projects, NoticeSettingsService settings,
			NoticeRecipients recipients, NoticeLinkProperties links, MessageSource messages) {
		this.projects = projects;
		this.settings = settings;
		this.recipients = recipients;
		this.links = links;
		this.messages = messages;
	}

	/**
	 * The kind of notice of this rule.
	 *
	 * @return {@link NoticeType#CLIENT_CONTRACT_END}
	 */
	@Override
	public NoticeType type() {
		return NoticeType.CLIENT_CONTRACT_END;
	}

	/**
	 * One notice per active project whose client contract ends between today and the first threshold,
	 * both included (spec CA-01, CA-02, CA-04). Projects without a contract end, inactive or already
	 * ended give nothing (spec CA-05, CA-09). A project whose notice cannot be built is logged and
	 * skipped, so it never hides the others.
	 *
	 * @param today the day of the run, in the business time zone
	 * @return the notices due that day, soonest contract end first
	 */
	@Override
	public List<NoticeCandidate> dueOn(LocalDate today) {
		List<ContractEndingProject> ending = projects.contractsEndingBetween(today,
				today.plusDays(settings.sendDays(type()).getFirst()));
		if (ending.isEmpty()) {
			return List.of();
		}
		List<String> customerSuccess = recipients.of(NoticeType.CLIENT_CONTRACT_END, Role.CUSTOMER_SUCCESS);
		List<String> operations = recipients.of(NoticeType.CLIENT_CONTRACT_END, Role.OPERATIONS_ADMINISTRATOR);
		List<NoticeCandidate> due = new ArrayList<>();
		for (ContractEndingProject project : ending) {
			try {
				due.add(candidate(project, today, customerSuccess, operations));
			}
			catch (RuntimeException ex) {
				log.error("Client contract end notice of project {} could not be built", project.id(), ex);
			}
		}
		return due;
	}

	/**
	 * The client contract end notice of the project whose contract ends soonest, built as on its first notice.
	 *
	 * @param today the day of the request, in the business time zone
	 * @return the notice, or empty when no active project's contract ends in the next year
	 */
	@Override
	public Optional<NoticeCandidate> preview(LocalDate today) {
		return projects.contractsEndingBetween(today, today.plusDays(PREVIEW_DAYS))
			.stream()
			.findFirst()
			.map(project -> candidate(project,
					NoticeRule.firstNoticeDay(project.contractEndDate(), settings.sendDays(type()).getFirst(), today),
					recipients.of(type(), Role.CUSTOMER_SUCCESS), recipients.of(type(), Role.OPERATIONS_ADMINISTRATOR)));
	}

	/**
	 * The step reached with some days left: the reminder from the second threshold down to the end
	 * date, the first notice before it (design Decision 2).
	 *
	 * @param daysLeft calendar days from the day of the run to the contract end, not negative
	 * @return {@link #SECOND_STEP} or {@link #FIRST_STEP}
	 */
	int stepFor(long daysLeft) {
		return daysLeft <= settings.sendDays(type()).get(1) ? SECOND_STEP : FIRST_STEP;
	}

	private NoticeCandidate candidate(ContractEndingProject project, LocalDate today, List<String> customerSuccess,
			List<String> operations) {
		long daysLeft = ChronoUnit.DAYS.between(today, project.contractEndDate());
		String days = days(daysLeft);
		String endDate = DATE.format(project.contractEndDate());
		String subject = text("subject", project.clientName(), project.projectName(), days);
		List<String> to = customerSuccess;
		List<String> cc = operations;
		if (to.isEmpty()) {
			// SCRUM-313 CA-05: Operations still gets it, marked, and the missing users show in the log
			log.warn("No active Customer Success user: client contract end notice of project {} goes to Operations only",
					project.id());
			to = operations;
			cc = List.of();
			subject = text("subject.no-recipient", subject);
		}
		if (to.isEmpty()) {
			// SCRUM-313 CA-06: recorded anyway, its delivery fails with the reason
			log.warn("No active Operations user either: client contract end notice of project {} has no recipient",
					project.id());
		}
		Optional<String> url = links.projectUrl(project.id());
		NoticeContent content = new NoticeContent(text("title"),
				text("intro", project.clientName(), project.projectName(), endDate, days),
				List.of(text("column.client"), text("column.project"), text("column.end"), text("column.days"),
						text("column.team")),
				List.of(List.of(project.clientName(), project.projectName(), endDate, days,
						Long.toString(project.teamSize()))),
				url.map(link -> text("action")).orElse(null), url.orElse(null));
		return new NoticeCandidate("project:" + project.id(), project.contractEndDate(), stepFor(daysLeft), to, cc,
				subject, content, List.of());
	}

	/** «hoy», «1 día» or «N días», as the subject and the intro say it. */
	private String days(long daysLeft) {
		if (daysLeft == 0) {
			return text("days.today");
		}
		return daysLeft == 1 ? text("days.one") : text("days", Long.toString(daysLeft));
	}

	private String text(String key, Object... args) {
		return messages.getMessage(KEYS + key, args, SPANISH);
	}

}
