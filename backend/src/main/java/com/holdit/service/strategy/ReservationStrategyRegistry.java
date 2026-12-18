package com.holdit.service.strategy;

import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class ReservationStrategyRegistry {

	private final Map<ReservationStrategyType, ReservationStrategy> strategies;

	public ReservationStrategyRegistry(
			NaiveReservationStrategy naive,
			PessimisticLockReservationStrategy pessimistic,
			OptimisticVersionReservationStrategy optimistic) {
		this.strategies = Map.of(
				ReservationStrategyType.NAIVE, naive,
				ReservationStrategyType.PESSIMISTIC_LOCK, pessimistic,
				ReservationStrategyType.OPTIMISTIC_VERSION, optimistic);
	}

	public ReservationStrategy get(ReservationStrategyType type) {
		return strategies.get(type);
	}
}
