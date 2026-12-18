package com.holdit.service.strategy;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.entity.Item;
import com.holdit.service.ReservationSupport;

@Component
public class NaiveReservationStrategy implements ReservationStrategy {

	private final ReservationSupport reservationSupport;

	public NaiveReservationStrategy(ReservationSupport reservationSupport) {
		this.reservationSupport = reservationSupport;
	}

	@Override
	@Transactional
	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		Item item = reservationSupport.findItem(itemId);
		// Unsafe: concurrent requests can read the same available stock before either commits.
		return reservationSupport.createHold(item, request);
	}
}
