package com.holdit.service;

import java.time.Clock;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.OrderResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Order;
import com.holdit.entity.StockEvent;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.OrderRepository;
import com.holdit.repository.StockEventRepository;

@Service
public class HoldConfirmationService {

	private static final String ORDER_IDEMPOTENCY_CONSTRAINT = "orders_idempotency_key_key";
	private static final String ORDER_HOLD_CONSTRAINT = "orders_hold_id_key";

	private final HoldRepository holdRepository;
	private final OrderRepository orderRepository;
	private final StockEventRepository stockEventRepository;
	private final Clock clock;

	public HoldConfirmationService(
			HoldRepository holdRepository,
			OrderRepository orderRepository,
			StockEventRepository stockEventRepository,
			Clock clock) {
		this.holdRepository = holdRepository;
		this.orderRepository = orderRepository;
		this.stockEventRepository = stockEventRepository;
		this.clock = clock;
	}

	@Transactional
	public OrderConfirmationResult confirm(Long holdId, String idempotencyKey) {
		Hold hold = holdRepository.findByIdForUpdate(holdId)
				.orElseThrow(() -> new HoldNotFoundException(holdId));

		Optional<Order> existingForHold = orderRepository.findByHold_IdAndIdempotencyKey(holdId, idempotencyKey);
		if (existingForHold.isPresent()) {
			return new OrderConfirmationResult(toResponse(existingForHold.get()), false);
		}

		if (orderRepository.findByIdempotencyKey(idempotencyKey).isPresent()) {
			throw new IdempotencyKeyConflictException("Idempotency-Key has already been used for another order.");
		}

		if (hold.getStatus() == HoldStatus.CONFIRMED) {
			throw new HoldConfirmationConflictException(
					"Hold " + holdId + " has already been confirmed with a different Idempotency-Key.");
		}
		if (hold.getStatus() == HoldStatus.EXPIRED
				|| (hold.getStatus() == HoldStatus.ACTIVE && !hold.getExpiresAt().isAfter(clock.instant()))) {
			throw new HoldConfirmationConflictException("Hold " + holdId + " has expired and cannot be confirmed.");
		}

		hold.setStatus(HoldStatus.CONFIRMED);
		stockEventRepository.saveAndFlush(
				new StockEvent(hold.getItem(), StockEventType.HOLD_CONFIRMED, hold.getQty()));

		Order order;
		try {
			order = orderRepository.saveAndFlush(new Order(hold, idempotencyKey));
		} catch (DataIntegrityViolationException exception) {
			String constraintName = getConstraintName(exception);
			if (ORDER_IDEMPOTENCY_CONSTRAINT.equals(constraintName)) {
				throw new IdempotencyKeyConflictException(
						"Idempotency-Key has already been used for another order.");
			}
			if (ORDER_HOLD_CONSTRAINT.equals(constraintName)) {
				throw new HoldConfirmationConflictException("An order already exists for hold " + holdId + ".");
			}
			throw exception;
		}

		return new OrderConfirmationResult(toResponse(order), true);
	}

	private String getConstraintName(DataIntegrityViolationException exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof ConstraintViolationException violation) {
				return violation.getConstraintName();
			}
			cause = cause.getCause();
		}
		return null;
	}

	private OrderResponse toResponse(Order order) {
		return new OrderResponse(
				order.getId(),
				order.getHold().getId(),
				order.getIdempotencyKey(),
				order.getCreatedAt());
	}
}
