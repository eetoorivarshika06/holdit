package com.holdit;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.ItemDetailsResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Item;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.ItemRepository;
import com.holdit.repository.OrderRepository;
import com.holdit.repository.StockEventRepository;
import com.holdit.service.HoldConfirmationConflictException;
import com.holdit.service.HoldConfirmationService;
import com.holdit.service.ItemService;
import com.holdit.worker.HoldExpiryWorker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
		"holdit.expiry.enabled=false",
		"spring.datasource.hikari.maximum-pool-size=30"
})
@Testcontainers
@Import(HoldExpiryWorkerTests.TestClockConfiguration.class)
class HoldExpiryWorkerTests extends PostgresIntegrationTest {

	private static final Instant TEST_NOW = Instant.parse("2026-01-02T03:04:05Z");
	private static final int CONFIRMATION_THREADS = 20;

	@Autowired
	private HoldExpiryWorker worker;

	@Autowired
	private MutableClock clock;

	@Autowired
	private ItemRepository itemRepository;

	@Autowired
	private HoldRepository holdRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private StockEventRepository stockEventRepository;

	@Autowired
	private ItemService itemService;

	@Autowired
	private HoldConfirmationService holdConfirmationService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void resetClock() {
		clock.setInstant(TEST_NOW);
	}

	@Test
	void expiresPastActiveHoldAndAddsOneEvent() {
		Item item = createItem(5);
		Hold hold = createHold(item, 2, HoldStatus.ACTIVE, TEST_NOW.minusSeconds(1));

		assertThat(worker.expireExpiredHolds()).isEqualTo(1);

		assertThat(holdRepository.findById(hold.getId()).orElseThrow().getStatus()).isEqualTo(HoldStatus.EXPIRED);
		assertThat(expiredEventCount(item)).isEqualTo(1);
	}

	@Test
	void leavesNotYetExpiredHoldUntouched() {
		Item item = createItem(5);
		Hold hold = createHold(item, 2, HoldStatus.ACTIVE, TEST_NOW.plusSeconds(1));

		assertThat(worker.expireExpiredHolds()).isZero();

		assertThat(holdRepository.findById(hold.getId()).orElseThrow().getStatus()).isEqualTo(HoldStatus.ACTIVE);
		assertThat(expiredEventCount(item)).isZero();
	}

	@Test
	void expiryRestoresAvailableStock() {
		Item item = createItem(2);
		createHold(item, 2, HoldStatus.ACTIVE, TEST_NOW.minusMillis(1));

		assertThat(itemService.getItem(item.getId()).available()).isZero();
		worker.expireExpiredHolds();

		ItemDetailsResponse details = itemService.getItem(item.getId());
		assertThat(details.activeHolds()).isZero();
		assertThat(details.confirmedQty()).isZero();
		assertThat(details.available()).isEqualTo(details.totalStock());
	}

	@Test
	void repeatedWorkerRunsDoNotDuplicateExpiryEvents() {
		Item item = createItem(3);
		Hold hold = createHold(item, 1, HoldStatus.ACTIVE, TEST_NOW.minusSeconds(1));

		assertThat(worker.expireExpiredHolds()).isEqualTo(1);
		assertThat(worker.expireExpiredHolds()).isZero();

		assertThat(holdRepository.findById(hold.getId()).orElseThrow().getStatus()).isEqualTo(HoldStatus.EXPIRED);
		assertThat(expiredEventCount(item)).isEqualTo(1);
	}

	@Test
	void aWorkerExpiredHoldCannotBeConfirmed() {
		Item item = createItem(3);
		Hold hold = createHold(item, 1, HoldStatus.ACTIVE, TEST_NOW.minusSeconds(1));
		worker.expireExpiredHolds();

		assertThatThrownBy(() -> holdConfirmationService.confirm(hold.getId(), UUID.randomUUID().toString()))
				.isInstanceOf(HoldConfirmationConflictException.class)
				.hasMessageContaining("expired");
		assertThat(orderRepository.countByHold_Id(hold.getId())).isZero();
	}

	@Test
	void confirmationAndExpiryRacePreservesHoldStateAndStockInvariant() throws Exception {
		Item item = createItem(CONFIRMATION_THREADS);
		List<Hold> holds = new ArrayList<>(CONFIRMATION_THREADS);
		for (int i = 0; i < CONFIRMATION_THREADS; i++) {
			Instant expiresAt = i < CONFIRMATION_THREADS / 2
					? TEST_NOW.minusMillis(1)
					: TEST_NOW.plusMillis(1);
			holds.add(createHold(item, 1, HoldStatus.ACTIVE, expiresAt));
		}
		assertStockInvariant(item.getId());

		ExecutorService executor = Executors.newFixedThreadPool(CONFIRMATION_THREADS + 1);
		CountDownLatch ready = new CountDownLatch(CONFIRMATION_THREADS + 1);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<ConfirmationOutcome>> confirmationFutures = new ArrayList<>(CONFIRMATION_THREADS);
		int expiredDuringRace = 0;
		try {
			for (Hold hold : holds) {
				confirmationFutures.add(executor.submit(() -> {
					ready.countDown();
					if (!start.await(10, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Timed out waiting for the race start gate.");
					}
					ConfirmationOutcome outcome;
					try {
						holdConfirmationService.confirm(hold.getId(), UUID.randomUUID().toString());
						outcome = ConfirmationOutcome.CONFIRMED;
					} catch (HoldConfirmationConflictException exception) {
						outcome = ConfirmationOutcome.REJECTED;
					}
					assertStockInvariant(item.getId());
					return outcome;
				}));
			}

			Future<Integer> expiryFuture = executor.submit(() -> {
				ready.countDown();
				if (!start.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Timed out waiting for the expiry worker start gate.");
				}
				int expired = worker.expireExpiredHolds();
				assertStockInvariant(item.getId());
				return expired;
			});

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			clock.setInstant(TEST_NOW);
			start.countDown();

			int confirmed = 0;
			int rejected = 0;
			for (Future<ConfirmationOutcome> future : confirmationFutures) {
				if (future.get(30, TimeUnit.SECONDS) == ConfirmationOutcome.CONFIRMED) {
					confirmed++;
				} else {
					rejected++;
				}
			}
			expiredDuringRace = expiryFuture.get(30, TimeUnit.SECONDS);
			assertThat(expiredDuringRace).isBetween(0, CONFIRMATION_THREADS / 2);
			assertThat(confirmed).isEqualTo(CONFIRMATION_THREADS / 2);
			assertThat(rejected).isEqualTo(CONFIRMATION_THREADS / 2);
		} finally {
			start.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(worker.expireExpiredHolds())
				.isEqualTo(CONFIRMATION_THREADS / 2 - expiredDuringRace);
		for (Hold original : holds) {
			Hold finalHold = holdRepository.findById(original.getId()).orElseThrow();
			assertThat(finalHold.getStatus()).isNotEqualTo(HoldStatus.ACTIVE);
			if (finalHold.getStatus() == HoldStatus.CONFIRMED) {
				assertThat(orderRepository.countByHold_Id(finalHold.getId())).isEqualTo(1);
			} else {
				assertThat(finalHold.getStatus()).isEqualTo(HoldStatus.EXPIRED);
				assertThat(orderRepository.countByHold_Id(finalHold.getId())).isZero();
			}
		}

		assertThat(expiredEventCount(item)).isEqualTo(CONFIRMATION_THREADS / 2);
		assertThat(stockEventRepository.countByItem_IdAndType(item.getId(), StockEventType.HOLD_CONFIRMED))
				.isEqualTo(CONFIRMATION_THREADS / 2);
		assertStockInvariant(item.getId());
	}

	private Item createItem(int totalStock) {
		return itemRepository.saveAndFlush(new Item("expiry-item-" + UUID.randomUUID(), totalStock));
	}

	private Hold createHold(Item item, int qty, HoldStatus status, Instant expiresAt) {
		return holdRepository.saveAndFlush(new Hold(
				item,
				"expiry-user-" + UUID.randomUUID(),
				qty,
				status,
				expiresAt,
				"expiry-hold-" + UUID.randomUUID()));
	}

	private long expiredEventCount(Item item) {
		return stockEventRepository.countByItem_IdAndType(item.getId(), StockEventType.HOLD_EXPIRED);
	}

	private void assertStockInvariant(Long itemId) {
		long reservedQty = jdbcTemplate.queryForObject("""
				SELECT COALESCE(SUM(qty), 0)
				FROM holds
				WHERE item_id = ? AND status IN ('ACTIVE', 'CONFIRMED')
				""", Long.class, itemId);
		int totalStock = itemRepository.findById(itemId).orElseThrow().getTotalStock();
		assertThat((long) totalStock).isGreaterThanOrEqualTo(reservedQty);
	}

	private enum ConfirmationOutcome {
		CONFIRMED,
		REJECTED
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestClockConfiguration {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(TEST_NOW);
		}
	}

	static class MutableClock extends Clock {

		private final AtomicReference<Instant> instant;

		MutableClock(Instant initialInstant) {
			this.instant = new AtomicReference<>(initialInstant);
		}

		void setInstant(Instant instant) {
			this.instant.set(instant);
		}

		@Override
		public Instant instant() {
			return instant.get();
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("UTC");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return Clock.fixed(instant(), zone);
		}
	}
}
