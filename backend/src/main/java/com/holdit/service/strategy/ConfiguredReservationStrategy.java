package com.holdit.service.strategy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;

@Component
@Primary
public class ConfiguredReservationStrategy implements ReservationStrategy {

	private final ReservationStrategy selectedStrategy;

	public ConfiguredReservationStrategy(
			ReservationStrategyRegistry registry,
			@Value("${holdit.reservation.strategy:PESSIMISTIC_LOCK}") String strategyName) {
		this.selectedStrategy = registry.get(ReservationStrategyType.valueOf(strategyName));
	}

	@Override
	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		return selectedStrategy.createHold(itemId, request);
	}
}
