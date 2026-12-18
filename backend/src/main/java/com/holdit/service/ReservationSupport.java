package com.holdit.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Item;
import com.holdit.entity.StockEvent;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.ItemRepository;
import com.holdit.repository.StockEventRepository;

@Component
public class ReservationSupport {

	private static final String IDEMPOTENCY_CONSTRAINT = "holds_idempotency_key_key";

	private final ItemRepository itemRepository;
	private final HoldRepository holdRepository;
	private final StockEventRepository stockEventRepository;

	public ReservationSupport(
			ItemRepository itemRepository,
			HoldRepository holdRepository,
			StockEventRepository stockEventRepository) {
		this.itemRepository = itemRepository;
		this.holdRepository = holdRepository;
		this.stockEventRepository = stockEventRepository;
	}

	public Item findItem(Long itemId) {
		return itemRepository.findById(itemId).orElseThrow(() -> new ItemNotFoundException(itemId));
	}

	public Item findItemForUpdate(Long itemId) {
		return itemRepository.findByIdForUpdate(itemId).orElseThrow(() -> new ItemNotFoundException(itemId));
	}

	public HoldResponse createHold(Item item, CreateHoldRequest request) {
		assertIdempotencyKeyAvailable(request.idempotencyKey());
		assertStockAvailable(item, request.qty());
		return persistHoldAndEvent(item, request);
	}

	public void assertIdempotencyKeyAvailable(String idempotencyKey) {
		if (holdRepository.existsByIdempotencyKey(idempotencyKey)) {
			throw new IdempotencyKeyConflictException();
		}
	}

	public void assertStockAvailable(Item item, int requestedQty) {
		long available = availableStock(item);
		if (available < requestedQty) {
			throw new InsufficientStockException(requestedQty, available);
		}
	}

	public HoldResponse persistHoldAndEvent(Item item, CreateHoldRequest request) {
		Hold hold = new Hold(
				item,
				request.userId(),
				request.qty(),
				HoldStatus.ACTIVE,
				Instant.now().plus(5, ChronoUnit.MINUTES),
				request.idempotencyKey());
		Hold savedHold;
		try {
			savedHold = holdRepository.saveAndFlush(hold);
		} catch (DataIntegrityViolationException exception) {
			if (isIdempotencyKeyConflict(exception)) {
				throw new IdempotencyKeyConflictException();
			}
			throw exception;
		}

		stockEventRepository.saveAndFlush(new StockEvent(item, StockEventType.HOLD_CREATED, request.qty()));
		return toHoldResponse(savedHold);
	}

	private long availableStock(Item item) {
		long activeHolds = holdRepository.sumQtyByItemIdAndStatus(item.getId(), HoldStatus.ACTIVE);
		long confirmedQty = holdRepository.sumQtyByItemIdAndStatus(item.getId(), HoldStatus.CONFIRMED);
		return item.getTotalStock() - activeHolds - confirmedQty;
	}

	private boolean isIdempotencyKeyConflict(DataIntegrityViolationException exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof ConstraintViolationException violation) {
				return IDEMPOTENCY_CONSTRAINT.equals(violation.getConstraintName());
			}
			cause = cause.getCause();
		}
		return false;
	}

	private HoldResponse toHoldResponse(Hold hold) {
		return new HoldResponse(
				hold.getId(),
				hold.getItem().getId(),
				hold.getUserId(),
				hold.getQty(),
				hold.getStatus(),
				hold.getExpiresAt(),
				hold.getIdempotencyKey(),
				hold.getCreatedAt());
	}
}
