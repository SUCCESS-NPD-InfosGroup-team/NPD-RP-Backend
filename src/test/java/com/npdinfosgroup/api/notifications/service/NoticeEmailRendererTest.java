package com.npdinfosgroup.api.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.npdinfosgroup.api.notifications.dto.NoticeContent;
import com.npdinfosgroup.api.notifications.dto.RenderedEmail;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * The shared layout of the notices (SCRUM-28 spec CA-02) with the real template and a Thymeleaf engine
 * configured like Spring Boot's: every part rendered, every value escaped, and a complete plain text.
 */
class NoticeEmailRendererTest {

	private static final NoticeContent CONTRACTS = new NoticeContent("Contratos por vencer",
			"Estos proyectos terminan su contrato con el cliente en los próximos 30 días.",
			List.of("Proyecto", "Cliente", "Fin de contrato"),
			List.of(List.of("Portal Banesco", "Banesco", "15/01/2027"), List.of("App Copa", "Copa", "20/01/2027")),
			"Ver en NPD Planner", "https://npd.example.com/proyectos");

	private final NoticeEmailRenderer renderer = new NoticeEmailRenderer(engine());

	/** Header, title, intro, table, button and footer are all in the HTML. */
	@Test
	void rendersEveryPartOfTheLayout() {
		String html = renderer.render(CONTRACTS).html();

		assertThat(html).contains("NPD Planner", "<h1", "Contratos por vencer", "próximos 30 días", "Fin de contrato",
				"Portal Banesco", "20/01/2027", "href=\"https://npd.example.com/proyectos\"", "Ver en NPD Planner",
				NoticeEmailRenderer.FOOTER)
			.doesNotContain("parser-level comment");
	}

	/** A name with HTML stays text: it can never inject markup or a script into the e-mail. */
	@Test
	void escapesEveryValue() {
		NoticeContent content = new NoticeContent("Aviso <b>", null, List.of("Nombre"),
				List.of(List.of("<script>alert(1)</script>")), null, null);

		String html = renderer.render(content).html();

		assertThat(html).doesNotContain("<script>", "<b>").contains("&lt;script&gt;", "Aviso &lt;b&gt;");
	}

	/** Without intro, rows or action, those parts are left out. */
	@Test
	void leavesOutTheOptionalParts() {
		RenderedEmail email = renderer.render(new NoticeContent("Sin pendientes", null, null, null, null, null));

		assertThat(email.html()).doesNotContain("<th", "href=");
		assertThat(email.text()).isEqualTo("Sin pendientes\n\n" + NoticeEmailRenderer.FOOTER);
	}

	/** The plain text has one line per row, each value after its column, and the link. */
	@Test
	void buildsTheWholePlainText() {
		String text = renderer.render(CONTRACTS).text();

		assertThat(text).isEqualTo("""
				Contratos por vencer

				Estos proyectos terminan su contrato con el cliente en los próximos 30 días.

				- Proyecto: Portal Banesco · Cliente: Banesco · Fin de contrato: 15/01/2027
				- Proyecto: App Copa · Cliente: Copa · Fin de contrato: 20/01/2027

				Ver en NPD Planner: https://npd.example.com/proyectos

				""" + NoticeEmailRenderer.FOOTER);
	}

	private static SpringTemplateEngine engine() {
		ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
		resolver.setPrefix("templates/");
		resolver.setSuffix(".html");
		resolver.setTemplateMode(TemplateMode.HTML);
		resolver.setCharacterEncoding("UTF-8");
		SpringTemplateEngine engine = new SpringTemplateEngine();
		engine.setTemplateResolver(resolver);
		return engine;
	}

}
