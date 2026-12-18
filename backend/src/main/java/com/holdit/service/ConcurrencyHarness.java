package com.holdit.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.ItemInvariantResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.entity.HoldStatus;
import com.holdit.repository.HoldRepository;
import com.holdit.service.strategy.ReservationStrategy;
import com.holdit.service.strategy.ReservationStrategyRegistry;
import com.holdit.service.strategy.ReservationStrategyType;
import org.springframework.stereotype.Component;

@Component
public class ConcurrencyHarness {

	private static final int TOTAL_STOCK = 100;
	private static final int REQUEST_COUNT = 200;
	private static final long ROUND_TIMEOUT_SECONDS = 120;
	private static final long START_TIMEOUT_SECONDS = 30;
	private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

	private final ItemService itemService;
	private final HoldRepository holdRepository;
	private final InvariantService invariantService;
	private final ReservationStrategyRegistry strategyRegistry;

	public ConcurrencyHarness(
			ItemService itemService,
			HoldRepository holdRepository,
			InvariantService invariantService,
			ReservationStrategyRegistry strategyRegistry) {
		this.itemService = itemService;
		this.holdRepository = holdRepository;
		this.invariantService = invariantService;
		this.strategyRegistry = strategyRegistry;
	}

	public Result runRound() throws InterruptedException, TimeoutException {
		ItemResponse item = itemService.createItem(new CreateItemRequest("concurrency-" + UUID.randomUUID(), TOTAL_STOCK));
		Execution execution = runRequests(List.of(item), REQUEST_COUNT, itemService::createHold);
		int successfulHolds = 0;
		int rejectedHolds = 0;
		int errors = 0;
		List<String> errorMessages = new ArrayList<>();

		for (RequestOutcome outcome : execution.outcomes()) {
			switch (outcome.type()) {
				case SUCCESS -> successfulHolds++;
				case REJECTED -> rejectedHolds++;
				case GAVE_UP, ERROR -> {
					errors++;
					errorMessages.add(outcome.message());
				}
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
	}

	public BenchmarkResult runBenchmarkRound(List<ItemResponse> items, int requestCount)
			throws InterruptedException, TimeoutException {
		return runBenchmarkRound(items, requestCount, itemService::createHold);
	}

	public BenchmarkResult runSelectedRound(
			List<ItemResponse> items,
			int requestCount,
			ReservationStrategyType strategyType) throws InterruptedException, TimeoutException {
		ReservationStrategy strategy = strategyRegistry.get(strategyType);
		return runBenchmarkRound(items, requestCount, strategy::createHold);
	}

	private BenchmarkResult runBenchmarkRound(
			List<ItemResponse> items,
			int requestCount,
			HoldOperation holdOperation) throws InterruptedException, TimeoutException {
		if (items.isEmpty()) {
			throw new IllegalArgumentException("At least one item is required for a benchmark round.");
		}
		if (requestCount <= 0) {
			throw new IllegalArgumentException("Request count must be positive.");
		}

		Execution execution = runRequests(items, requestCount, holdOperation);
		int successfulHolds = 0;
		int rejectedHolds = 0;
		int optimisticGiveUps = 0;
		int errors = 0;
		List<Long> latencies = new ArrayList<>(execution.outcomes().size());
		List<String> errorMessages = new ArrayList<>();
		for (RequestOutcome outcome : execution.outcomes()) {
			latencies.add(outcome.latencyNanos());
			switch (outcome.type()) {
				case SUCCESS -> successfulHolds++;
				case REJECTED -> rejectedHolds++;
				case GAVE_UP -> optimisticGiveUps++;
				case ERROR -> {
					errors++;
					errorMessages.add(outcome.message());
				}
			}
		}

		long oversold = 0;
		boolean invariantPassed = true;
		List<String> invariantIssues = new ArrayList<>();
		for (ItemResponse item : items) {
			long reservedQty = holdRepository.sumQtyByItemIdAndStatus(item.id(), HoldStatus.ACTIVE)
					+ holdRepository.sumQtyByItemIdAndStatus(item.id(), HoldStatus.CONFIRMED);
			oversold += Math.max(0, reservedQty - item.totalStock());
			ItemInvariantResponse invariant = invariantService.checkItem(item.id());
			if (!invariant.ok()) {
				invariantPassed = false;
				invariantIssues.add("Item " + item.id() + ": " + invariant.violations());
			}
		}

		return new BenchmarkResult(
				successfulHolds,
				rejectedHolds,
				optimisticGiveUps,
				errors,
				oversold,
				invariantPassed,
				invariantIssues,
				latencies,
				execution.elapsedNanos(),
				errorMessages);
	}

	private Execution runRequests(List<ItemResponse> items, int requestCount, HoldOperation holdOperation)
			throws InterruptedException, TimeoutException {
		ExecutorService executor = Executors.newFixedThreadPool(requestCount);
		CountDownLatch ready = new CountDownLatch(requestCount);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<RequestOutcome>> futures = new ArrayList<>(requestCount);
		String roundId = UUID.randomUUID().toString();

		try {
			for (int requestNumber = 0; requestNumber < requestCount; requestNumber++) {
				int requestId = requestNumber;
				futures.add(executor.submit(
						() -> executeHold(items, roundId, requestId, ready, start, holdOperation)));
			}

			if (!ready.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out waiting for all hold workers to reach the start gate.");
			}
			long startedAt = System.nanoTime();
			start.countDown();

			long deadline = startedAt + TimeUnit.SECONDS.toNanos(ROUND_TIMEOUT_SECONDS);
			List<RequestOutcome> outcomes = new ArrayList<>(requestCount);
			for (Future<RequestOutcome> future : futures) {
				long remainingNanos = deadline - System.nanoTime();
				if (remainingNanos <= 0) {
					throw new TimeoutException("Timed out waiting for all concurrent hold requests.");
				}
				try {
					outcomes.add(future.get(remainingNanos, TimeUnit.NANOSECONDS));
				} catch (ExecutionException exception) {
					outcomes.add(new RequestOutcome(
							OutcomeType.ERROR,
							exception.getCause().toString(),
							0));
				}
			}
			return new Execution(List.copyOf(outcomes), System.nanoTime() - startedAt);
		} finally {
			start.countDown();
			executor.shutdownNow();
			if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Concurrent hold workers did not stop before the shutdown timeout.");
			}
		}
	}

	private RequestOutcome executeHold(
			List<ItemResponse> items,
			String roundId,
			int requestId,
			CountDownLatch ready,
			CountDownLatch start,
			HoldOperation holdOperation) throws InterruptedException {
		ready.countDown();
		if (!start.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
			return new RequestOutcome(OutcomeType.ERROR, "Timed out waiting for the start gate.", 0);
		}

		long startedAt = System.nanoTime();
		ItemResponse item = items.get(ThreadLocalRandom.current().nextInt(items.size()));
		try {
			holdOperation.create(
					item.id(),
					new CreateHoldRequest(
							"user-" + roundId + "-" + requestId,
							1,
							"hold-" + roundId + "-" + requestId));
			return outcome(OutcomeType.SUCCESS, "", startedAt);
		} catch (InsufficientStockException exception) {
			return outcome(OutcomeType.REJECTED, exception.getMessage(), startedAt);
		} catch (OptimisticRetryExhaustedException exception) {
			return outcome(OutcomeType.GAVE_UP, exception.getMessage(), startedAt);
		} catch (RuntimeException exception) {
			return outcome(
					OutcomeType.ERROR,
					exception.getClass().getSimpleName() + ": " + exception.getMessage(),
					startedAt);
		}
	}

	private RequestOutcome outcome(OutcomeType type, String message, long startedAt) {
		return new RequestOutcome(type, message, System.nanoTime() - startedAt);
	}

	@FunctionalInterface
	private interface HoldOperation {
		void create(Long itemId, CreateHoldRequest request);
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

	public record BenchmarkResult(
			int successfulHolds,
			int soldOutRejections,
			int optimisticGiveUps,
			int errors,
			long oversold,
			boolean invariantPassed,
			List<String> invariantIssues,
			List<Long> latencyNanos,
			long elapsedNanos,
			List<String> errorMessages) {
		public BenchmarkResult {
			invariantIssues = List.copyOf(invariantIssues);
			latencyNanos = List.copyOf(latencyNanos);
			errorMessages = List.copyOf(errorMessages);
		}
	}

	private record Execution(List<RequestOutcome> outcomes, long elapsedNanos) {
	}

	private record RequestOutcome(OutcomeType type, String message, long latencyNanos) {
	}

	private enum OutcomeType {
		SUCCESS,
		REJECTED,
		GAVE_UP,
		ERROR
	}
}
