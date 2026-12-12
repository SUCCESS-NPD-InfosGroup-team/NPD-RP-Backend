package com.npdinfosgroup.api.history.service.mapper;

import static com.npdinfosgroup.api.history.HistoryEntryFixture.evaluation;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.incident;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.initialRole;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.recognition;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.roleChange;
import static com.npdinfosgroup.api.history.HistoryEntryFixture.withId;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;

import com.npdinfosgroup.api.history.HistoryEntryFixture;
import com.npdinfosgroup.api.history.dto.response.EvaluationDetail;
import com.npdinfosgroup.api.history.dto.response.IncidentDetail;
import com.npdinfosgroup.api.history.dto.response.RoleChangeDetail;
import com.npdinfosgroup.api.history.dto.response.TimelineEntryResponse;
import com.npdinfosgroup.api.history.persistence.entity.EvaluationKind;
import com.npdinfosgroup.api.history.persistence.entity.IncidentSeverity;
import com.npdinfosgroup.api.history.persistence.entity.IncidentType;
import com.npdinfosgroup.api.planner.dto.response.IdName;
import org.junit.jupiter.api.Test;

/**
 * The card of each type of entry carries its own detail and no other (HU-05 CA-06).
 */
class TimelineMapperTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 14);

	/** "Dilema" stands for a value deactivated after the evaluation was logged: it is still named. */
	private static final Map<Long, String> TALENT_REVIEWS = Map.of(1L, "Futuro prometedor", 4L, "Dilema");

	private final TimelineMapper mapper = new TimelineMapper();

	/** An evaluation: kind, Talent Review with its name, rating and feedback source. */
	@Test
	void mapsAnEvaluation() {
		TimelineEntryResponse card = mapper
			.toEntry(withId(41, evaluation(7, DAY, EvaluationKind.PROBATION, (short) 4, 3)), TALENT_REVIEWS);

		assertThat(card.id()).isEqualTo(41);
		assertThat(card.date()).isEqualTo(DAY);
		assertThat(card.loggedBy()).isEqualTo(HistoryEntryFixture.AUTHOR);
		assertThat(card.description()).isEqualTo("Buen dominio funcional.");
		assertThat(card.evaluation()).isEqualTo(new EvaluationDetail(EvaluationKind.PROBATION, new IdName(4, "Dilema"),
				3, "Gerencia de QA · Caja de Ahorros"));
		assertThat(card.incident()).isNull();
		assertThat(card.roleChange()).isNull();
	}

	/** A recognition: title and description, no detail object. */
	@Test
	void mapsARecognition() {
		TimelineEntryResponse card = mapper.toEntry(withId(42, recognition(7, DAY)), TALENT_REVIEWS);

		assertThat(card.title()).isEqualTo("Reconocimiento interno NPD");
		assertThat(card.evaluation()).isNull();
		assertThat(card.incident()).isNull();
		assertThat(card.roleChange()).isNull();
	}

	/** An incident: its type and its severity. */
	@Test
	void mapsAnIncident() {
		TimelineEntryResponse card = mapper.toEntry(withId(43, incident(7, DAY, IncidentSeverity.HIGH)), TALENT_REVIEWS);

		assertThat(card.title()).isEqualTo("Ausencia sin aviso");
		assertThat(card.incident()).isEqualTo(new IncidentDetail(IncidentType.ATTENDANCE, IncidentSeverity.HIGH));
		assertThat(card.evaluation()).isNull();
		assertThat(card.roleChange()).isNull();
	}

	/** A change of level, with the values before and after. */
	@Test
	void mapsARoleChange() {
		TimelineEntryResponse card = mapper.toEntry(withId(44, roleChange(7, DAY, 2, 3)), TALENT_REVIEWS);

		assertThat(card.roleChange()).isEqualTo(new RoleChangeDetail(false, "QA Funcional", "QA Funcional",
				(short) 2, (short) 3, "CAJA DE AHORROS", "Caja de Ahorros"));
		assertThat(card.evaluation()).isNull();
		assertThat(card.incident()).isNull();
	}

	/** The role at hire has nothing before it. */
	@Test
	void mapsTheInitialRole() {
		RoleChangeDetail detail = mapper.toEntry(withId(45, initialRole(7, DAY, 2)), TALENT_REVIEWS).roleChange();

		assertThat(detail.initial()).isTrue();
		assertThat(detail.previousRole()).isNull();
		assertThat(detail.previousLevel()).isNull();
		assertThat(detail.newLevel()).isEqualTo((short) 2);
	}

}
