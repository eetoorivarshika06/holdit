package com.holdit.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.ItemDetailsResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Item;
import com.holdit.entity.StockEvent;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.ItemRepository;
import com.holdit.repository.StockEventRepository;

@Service
public class ItemService {

	private static final String IDEMPOTENCY_CONSTRAINT = "holds_idempotency_key_key";

	private final ItemRepository itemRepository;
	private final HoldRepository holdRepository;
	private final StockEventRepository stockEventRepository;

	public ItemService(
			ItemRepository itemRepository,
			HoldRepository holdRepository,
			StockEventRepository stockEventRepository) {
		this.itemRepository = itemRepository;
		this.holdRepository = holdRepository;
		this.stockEventRepository = stockEventRepository;
	}

	@Transactional
	public ItemResponse createItem(CreateItemRequest request) {
		Item item = itemRepository.saveAndFlush(new Item(request.name(), request.totalStock()));
		return toItemResponse(item);
	}

	@Transactional(readOnly = true)
	public ItemDetailsResponse getItem(Long itemId) {
		Item item = findItem(itemId);
		long activeHolds = holdRepository.sumQtyByItemIdAndStatus(itemId, HoldStatus.ACTIVE);
		long confirmedQty = holdRepository.sumQtyByItemIdAndStatus(itemId, HoldStatus.CONFIRMED);
		long available = item.getTotalStock() - activeHolds - confirmedQty;

		return new ItemDetailsResponse(
				item.getId(),
				item.getName(),
				item.getTotalStock(),
				activeHolds,
				confirmedQty,
				available);
	}

	@Transactional
	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		Item item = findItem(itemId);
		long activeHolds = holdRepository.sumQtyByItemIdAndStatus(itemId, HoldStatus.ACTIVE);
		long confirmedQty = holdRepository.sumQtyByItemIdAndStatus(itemId, HoldStatus.CONFIRMED);
		long available = item.getTotalStock() - activeHolds - confirmedQty;

		// NAIVE: intentionally has a race condition, fixed in Stage 4
		if (available < request.qty()) {
			throw new InsufficientStockException(request.qty(), available);
		}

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

	private Item findItem(Long itemId) {
		return itemRepository.findById(itemId).orElseThrow(() -> new ItemNotFoundException(itemId));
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

	private ItemResponse toItemResponse(Item item) {
		return new ItemResponse(item.getId(), item.getName(), item.getTotalStock());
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
