package com.holdit.service.strategy;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.entity.Item;
import com.holdit.service.ReservationSupport;

@Component
@ConditionalOnProperty(
		name = "holdit.reservation.strategy",
		havingValue = "PESSIMISTIC_LOCK",
		matchIfMissing = true)
public class PessimisticLockReservationStrategy implements ReservationStrategy {

	private final ReservationSupport reservationSupport;

	public PessimisticLockReservationStrategy(ReservationSupport reservationSupport) {
		this.reservationSupport = reservationSupport;
	}

	@Override
	@Transactional
	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		// Safe: the item row lock makes other reservations wait until this transaction commits.
		Item item = reservationSupport.findItemForUpdate(itemId);
		return reservationSupport.createHold(item, request);
	}
}
