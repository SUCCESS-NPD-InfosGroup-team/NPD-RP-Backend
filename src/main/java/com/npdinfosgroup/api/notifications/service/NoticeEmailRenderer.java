package com.npdinfosgroup.api.notifications.service;

import java.util.List;
import java.util.StringJoiner;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.dto.RenderedEmail;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Builds the HTML and plain-text bodies of a notice in the shared layout
 * ({@code docs/specs/SCRUM-28/design.md} Decision 2, spec CA-02): orange «NPD Planner» header, title,
 * intro, table, action button and brown footer. Each notice story only gives its {@link NoticeContent}.
 * <p>
 * The HTML comes from {@code templates/mail/layout.html}, where Thymeleaf escapes every value (names come
 * from the Excel import). The plain text, for clients that block HTML, is built here from the same content.
 */
@Service
public class NoticeEmailRenderer {

	/** Footer of every notice; also the last line of the plain text. */
	static final String FOOTER = "Aviso automático de NPD Planner. No respondas a este correo.";

	private static final String TEMPLATE = "mail/layout";

	private final ITemplateEngine templateEngine;

	/**
	 * Creates the renderer.
	 *
	 * @param templateEngine Thymeleaf's engine, configured by Spring Boot to read {@code templates/}
	 */
	NoticeEmailRenderer(ITemplateEngine templateEngine) {
		this.templateEngine = templateEngine;
	}

	/**
	 * Renders a notice in the shared layout.
	 *
	 * @param content title, intro, table and action of the notice
	 * @return the HTML body and its plain-text version
	 */
	public RenderedEmail render(NoticeContent content) {
		Context context = new Context();
		context.setVariable("content", content);
		context.setVariable("footer", FOOTER);
		return new RenderedEmail(templateEngine.process(TEMPLATE, context), text(content));
	}

	/** The plain-text version: one line per table row, each value after its column name. */
	private static String text(NoticeContent content) {
		StringBuilder text = new StringBuilder(content.title()).append("\n\n");
		if (content.intro() != null) {
			text.append(content.intro()).append("\n\n");
		}
		for (List<String> row : content.rows()) {
			StringJoiner line = new StringJoiner(" · ", "- ", "\n");
			for (int i = 0; i < row.size(); i++) {
				line.add(content.columns().get(i) + ": " + row.get(i));
			}
			text.append(line);
		}
		if (!content.rows().isEmpty()) {
			text.append('\n');
		}
		if (content.actionUrl() != null) {
			text.append(content.actionText()).append(": ").append(content.actionUrl()).append("\n\n");
		}
		return text.append(FOOTER).toString();
	}

}
