package com.holdit;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
		"holdit.reservation.strategy=PESSIMISTIC_LOCK",
		"spring.datasource.hikari.maximum-pool-size=50"
})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PessimisticLockConcurrencyTests extends AbstractConcurrencyStrategyTests {

	@Test
	void doesNotOversellWithPessimisticLocking() throws Exception {
		runFiveRounds("PESSIMISTIC_LOCK", true);
	}
}
