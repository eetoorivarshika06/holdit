package com.holdit;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.ItemResponse;
import com.holdit.repository.HoldRepository;
import com.holdit.service.IdempotencyKeyConflictException;
import com.holdit.service.ItemService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

abstract class AbstractConcurrencyStrategyTests extends PostgresIntegrationTest {

	private static final Logger LOGGER = LoggerFactory.getLogger(AbstractConcurrencyStrategyTests.class);
	private static final int ROUNDS = 5;
	private static final int REQUEST_COUNT = 200;
	private static final int TOTAL_STOCK = 100;

	@Autowired
	private ItemService itemService;

	@Autowired
	private HoldRepository holdRepository;

	protected void runFiveRounds(String strategyName, boolean assertSafe) throws Exception {
		ConcurrencyHarness harness = new ConcurrencyHarness(itemService, holdRepository);
		int totalOversold = 0;

		LOGGER.info("Strategy: {}", strategyName);
		LOGGER.info("Round | Successful | Rejected | Errors | Oversold | Active qty");
		LOGGER.info("------+------------+----------+--------+----------+-----------");
		for (int round = 1; round <= ROUNDS; round++) {
			ConcurrencyHarness.Result result = harness.runRound();
			LOGGER.info(
					String.format(
							"%5d | %10d | %8d | %6d | %8d | %10d",
							round,
							result.successfulHolds(),
							result.rejectedHolds(),
							result.errors(),
							result.oversold(),
							result.actualActiveHoldQty()));

			assertThat(result.successfulHolds() + result.rejectedHolds() + result.errors())
					.as("all %s requests should finish in round %s", REQUEST_COUNT, round)
					.isEqualTo(REQUEST_COUNT);
			assertThat(result.actualActiveHoldQty())
					.as("database ACTIVE hold total in round %s", round)
					.isEqualTo(result.successfulHolds());
			if (!result.errorMessages().isEmpty()) {
				LOGGER.warn("First request errors in round {}: {}", round, result.errorMessages().stream().limit(3).toList());
			}
			if (assertSafe) {
				assertThat(result.oversold())
						.as("oversold quantity in round %s", round)
						.isZero();
				assertThat(result.actualActiveHoldQty())
						.as("database ACTIVE hold total in round %s", round)
						.isLessThanOrEqualTo(TOTAL_STOCK);
			} else {
				assertThat(result.errors())
						.as("unexpected errors in round %s: %s", round, result.errorMessages())
						.isZero();
			}
			totalOversold += result.oversold();
		}

		LOGGER.info("Total oversold for {}: {}", strategyName, totalOversold);
		if ("NAIVE".equals(strategyName)) {
			if (totalOversold > 0) {
				LOGGER.info("Race condition observed: {} oversells", totalOversold);
			} else {
				LOGGER.info("Race condition not observed in these rounds (0 oversells).");
			}
		}
	}

	@Test
	void duplicateIdempotencyKeyIsRejectedForEveryStrategy() {
		ItemResponse item = itemService.createItem(
				new CreateItemRequest("idempotency-" + UUID.randomUUID(), 1));
		CreateHoldRequest request = new CreateHoldRequest("same-user", 1, UUID.randomUUID().toString());
		itemService.createHold(item.id(), request);

		assertThatThrownBy(() -> itemService.createHold(item.id(), request))
				.isInstanceOf(IdempotencyKeyConflictException.class);
	}
}
