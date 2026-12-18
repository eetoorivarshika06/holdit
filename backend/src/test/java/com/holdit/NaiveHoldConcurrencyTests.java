package com.holdit;

import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.repository.HoldRepository;
import com.holdit.service.ItemService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=50")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NaiveHoldConcurrencyTests extends PostgresIntegrationTest {

	private static final Logger LOGGER = LoggerFactory.getLogger(NaiveHoldConcurrencyTests.class);
	private static final int ROUNDS = 5;
	private static final int REQUEST_COUNT = 200;

	@Autowired
	private ItemService itemService;

	@Autowired
	private HoldRepository holdRepository;

	@Test
	void reportsOversellsForTheNaiveHoldStrategy() throws InterruptedException, TimeoutException {
		ConcurrencyHarness harness = new ConcurrencyHarness(itemService, holdRepository);
		int totalOversold = 0;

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
			assertThat(result.errors())
					.as("unexpected errors in round %s: %s", round, result.errorMessages())
					.isZero();
			assertThat(result.actualActiveHoldQty())
					.as("database ACTIVE hold total in round %s", round)
					.isEqualTo(result.successfulHolds());
			totalOversold += result.oversold();
		}

		LOGGER.info("Total oversold: {}", totalOversold);
		if (totalOversold > 0) {
			LOGGER.info("Race condition observed: {} oversells", totalOversold);
		} else {
			LOGGER.info("Race condition not observed in these rounds (0 oversells).");
		}
	}
}
