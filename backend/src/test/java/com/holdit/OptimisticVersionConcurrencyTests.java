package com.holdit;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.ItemResponse;
import com.holdit.entity.Item;
import com.holdit.repository.ItemRepository;
import com.holdit.service.ItemService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
		"holdit.reservation.strategy=OPTIMISTIC_VERSION",
		"spring.datasource.hikari.maximum-pool-size=50"
})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OptimisticVersionConcurrencyTests extends AbstractConcurrencyStrategyTests {

	@Autowired
	private ItemRepository itemRepository;

	@Autowired
	private ItemService itemService;

	@Test
	void doesNotOversellWithOptimisticVersioning() throws Exception {
		runFiveRounds("OPTIMISTIC_VERSION", true);
	}

	@Test
	void advancesItemVersionForEverySuccessfulHold() {
		ItemResponse item = itemService.createItem(new CreateItemRequest("version-" + UUID.randomUUID(), 3));
		long initialVersion = loadItem(item.id()).getVersion();

		itemService.createHold(item.id(), new CreateHoldRequest("user-1", 1, UUID.randomUUID().toString()));
		itemService.createHold(item.id(), new CreateHoldRequest("user-2", 1, UUID.randomUUID().toString()));

		assertThat(loadItem(item.id()).getVersion()).isEqualTo(initialVersion + 2);
	}

	private Item loadItem(Long itemId) {
		return itemRepository.findById(itemId).orElseThrow();
	}
}
