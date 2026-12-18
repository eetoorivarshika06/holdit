package com.holdit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import com.holdit.service.strategy.ReservationStrategyType;

public record SimulationRequest(
		@NotNull ReservationStrategyType strategy,
		@Min(1) @Max(1000) int threads,
		@Min(1) int stock,
		@Min(1) @Max(10) int rounds) {
}
