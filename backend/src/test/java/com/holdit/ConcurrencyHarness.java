package com.holdit;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.ItemInvariantResponse;
import com.holdit.entity.HoldStatus;
import com.holdit.service.InsufficientStockException;
import com.holdit.service.InvariantService;
import com.holdit.service.ItemService;
import com.holdit.repository.HoldRepository;

public class ConcurrencyHarness {

	private static final int TOTAL_STOCK = 100;
	private static final int REQUEST_COUNT = 200;
	private static final long ROUND_TIMEOUT_SECONDS = 120;
	private static final long START_TIMEOUT_SECONDS = 30;
	private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

	private final ItemService itemService;
	private final HoldRepository holdRepository;
	private final InvariantService invariantService;

	public ConcurrencyHarness(
			ItemService itemService,
			HoldRepository holdRepository,
			InvariantService invariantService) {
		this.itemService = itemService;
		this.holdRepository = holdRepository;
		this.invariantService = invariantService;
	}

	public Result runRound() throws InterruptedException, TimeoutException {
		ItemResponse item = itemService.createItem(new CreateItemRequest("concurrency-" + UUID.randomUUID(), TOTAL_STOCK));
		ExecutorService executor = Executors.newFixedThreadPool(REQUEST_COUNT);
		CountDownLatch ready = new CountDownLatch(REQUEST_COUNT);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Outcome>> futures = new ArrayList<>(REQUEST_COUNT);
		List<String> errorMessages = new ArrayList<>();

		try {
			String roundId = UUID.randomUUID().toString();
			for (int requestNumber = 0; requestNumber < REQUEST_COUNT; requestNumber++) {
				int requestId = requestNumber;
				futures.add(executor.submit(() -> executeHold(item.id(), roundId, requestId, ready, start)));
			}

			if (!ready.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out waiting for all hold workers to reach the start gate.");
			}
			start.countDown();

			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(ROUND_TIMEOUT_SECONDS);
			int successfulHolds = 0;
			int rejectedHolds = 0;
			int errors = 0;
			for (Future<Outcome> future : futures) {
				long remainingNanos = deadline - System.nanoTime();
				if (remainingNanos <= 0) {
					throw new TimeoutException("Timed out waiting for all concurrent hold requests.");
				}
				try {
					Outcome outcome = future.get(remainingNanos, TimeUnit.NANOSECONDS);
					switch (outcome.type()) {
						case SUCCESS -> successfulHolds++;
						case REJECTED -> rejectedHolds++;
						case ERROR -> {
							errors++;
							errorMessages.add(outcome.message());
						}
					}
				} catch (ExecutionException exception) {
					errors++;
					errorMessages.add(exception.getCause().toString());
				}
			}

			long actualActiveHoldQty = holdRepository.sumQtyByItemIdAndStatus(item.id(), HoldStatus.ACTIVE);
			int oversold = Math.max(0, successfulHolds - TOTAL_STOCK);
			ItemInvariantResponse invariant = invariantService.checkItem(item.id());
			return new Result(
					item.id(),
					successfulHolds,
					rejectedHolds,
					errors,
					oversold,
					actualActiveHoldQty,
					errorMessages,
					invariant);
		} finally {
			start.countDown();
			executor.shutdownNow();
			if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Concurrent hold workers did not stop before the shutdown timeout.");
			}
		}
	}

	private Outcome executeHold(
			Long itemId,
			String roundId,
			int requestId,
			CountDownLatch ready,
			CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
			return new Outcome(OutcomeType.ERROR, "Timed out waiting for the start gate.");
		}

		try {
			itemService.createHold(
					itemId,
					new CreateHoldRequest(
							"user-" + roundId + "-" + requestId,
							1,
							"hold-" + roundId + "-" + requestId));
			return new Outcome(OutcomeType.SUCCESS, "");
		} catch (InsufficientStockException exception) {
			return new Outcome(OutcomeType.REJECTED, exception.getMessage());
		} catch (RuntimeException exception) {
			return new Outcome(OutcomeType.ERROR, exception.getClass().getSimpleName() + ": " + exception.getMessage());
		}
	}

	public record Result(
			Long itemId,
			int successfulHolds,
			int rejectedHolds,
			int errors,
			int oversold,
			long actualActiveHoldQty,
			List<String> errorMessages,
			ItemInvariantResponse invariant) {
		public Result {
			errorMessages = List.copyOf(errorMessages);
		}
	}

	private record Outcome(OutcomeType type, String message) {
	}

	private enum OutcomeType {
		SUCCESS,
		REJECTED,
		ERROR
	}
}
