package com.holdit.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import org.springframework.stereotype.Service;

import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.SimulationRequest;
import com.holdit.dto.SimulationResponse;
import com.holdit.service.ConcurrencyHarness.BenchmarkResult;

@Service
public class SimulationService {

	private final ItemService itemService;
	private final ConcurrencyHarness concurrencyHarness;

	public SimulationService(ItemService itemService, ConcurrencyHarness concurrencyHarness) {
		this.itemService = itemService;
		this.concurrencyHarness = concurrencyHarness;
	}

	public SimulationResponse run(SimulationRequest request) {
		int successful = 0;
		int rejected = 0;
		int gaveUp = 0;
		long oversold = 0;
		long totalElapsedNanos = 0;
		boolean invariantOk = true;
		Long latestItemId = null;
		List<Long> latencies = new ArrayList<>(request.threads() * request.rounds());

		try {
			for (int round = 0; round < request.rounds(); round++) {
				ItemResponse item = itemService.createItem(new CreateItemRequest(
						"simulation-" + UUID.randomUUID(),
						request.stock()));
				latestItemId = item.id();
				BenchmarkResult result = concurrencyHarness.runSelectedRound(
						List.of(item),
						request.threads(),
						request.strategy());
				if (result.errors() > 0) {
					throw new SimulationExecutionException(
							"Simulation round " + (round + 1) + " had " + result.errors()
									+ " unexpected request error(s): "
									+ result.errorMessages().stream().limit(3).toList());
				}
				successful += result.successfulHolds();
				rejected += result.soldOutRejections();
				gaveUp += result.optimisticGiveUps();
				oversold += result.oversold();
				totalElapsedNanos += result.elapsedNanos();
				invariantOk &= result.invariantPassed();
				latencies.addAll(result.latencyNanos());
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new SimulationExecutionException("Simulation was interrupted.", exception);
		} catch (TimeoutException exception) {
			throw new SimulationExecutionException("Simulation exceeded its request timeout.", exception);
		}

		latencies.sort(Long::compareTo);
		double requestsPerSecond = latencies.size() / (totalElapsedNanos / 1_000_000_000.0);
		double p95Millis = latencies.get((int) Math.ceil(latencies.size() * 0.95) - 1) / 1_000_000.0;
		return new SimulationResponse(
				request.strategy(),
				request.threads(),
				request.stock(),
				successful,
				rejected,
				gaveUp,
				oversold,
				requestsPerSecond,
				p95Millis,
				invariantOk,
				latestItemId);
	}
}
