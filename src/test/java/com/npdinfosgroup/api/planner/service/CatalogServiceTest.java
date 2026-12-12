package com.npdinfosgroup.api.planner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.npdinfosgroup.api.planner.persistence.entity.Catalog;
import com.npdinfosgroup.api.planner.persistence.entity.CatalogEntity;
import com.npdinfosgroup.api.planner.persistence.repository.CatalogEntityRepository;
import com.npdinfosgroup.api.planner.persistence.repository.GenderRepository;
import com.npdinfosgroup.api.planner.persistence.repository.ResourceStatusRepository;
import org.junit.jupiter.api.Test;

/**
 * A catalog without repository is a programming error that must stop the application at start; the
 * names of a catalog cover every value.
 */
class CatalogServiceTest {

	/** Only the genders repository is given, so the other catalogs have none. */
	@Test
	void failsWhenACatalogHasNoRepository() {
		GenderRepository genders = mock();
		when(genders.catalog()).thenReturn(Catalog.GENDERS);

		assertThatThrownBy(() -> new CatalogService(List.of(genders), mock(ResourceStatusRepository.class)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageStartingWith("No repository for catalog ");
	}

	/** The names of a catalog include its inactive values, which old data may still point to. */
	@Test
	void namesEveryValueActiveOrNot() {
		List<CatalogEntityRepository<?, ?>> repositories = new ArrayList<>();
		for (Catalog catalog : Catalog.values()) {
			CatalogEntityRepository<?, ?> repository = mock();
			when(repository.catalog()).thenReturn(catalog);
			repositories.add(repository);
		}
		CatalogEntityRepository<?, ?> talentReviews = repositories.get(Catalog.TALENT_REVIEWS.ordinal());
		doReturn(List.of(value((short) 1, "Futuro prometedor", true), value((short) 4, "Dilema", false)))
			.when(talentReviews)
			.findAll();

		Map<Long, String> names = new CatalogService(repositories, mock(ResourceStatusRepository.class))
			.names(Catalog.TALENT_REVIEWS);

		assertThat(names).containsOnly(entry(1L, "Futuro prometedor"), entry(4L, "Dilema"));
	}

	private static CatalogEntity value(short id, String name, boolean active) {
		CatalogEntity value = mock();
		when(value.getId()).thenReturn(id);
		when(value.getName()).thenReturn(name);
		when(value.isActive()).thenReturn(active);
		return value;
	}

}
