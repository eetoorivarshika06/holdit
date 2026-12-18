package com.holdit.dto;

import com.holdit.service.strategy.ReservationStrategyType;

public record SimulationResponse(
		ReservationStrategyType strategy,
		int threads,
		int stock,
		int successful,
		int rejected,
		int gaveUp,
		long oversold,
		double requestsPerSecond,
		double p95Millis,
		boolean invariantOk,
		Long itemId) {
}
