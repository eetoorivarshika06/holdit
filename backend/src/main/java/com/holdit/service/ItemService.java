package com.holdit.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.ItemDetailsResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.ItemSummaryResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Item;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.ItemRepository;
import com.holdit.repository.ItemSummaryRepository;
import com.holdit.service.strategy.ReservationStrategy;

@Service
public class ItemService {

	private final ItemRepository itemRepository;
	private final HoldRepository holdRepository;
	private final ItemSummaryRepository itemSummaryRepository;
	private final ReservationStrategy reservationStrategy;

	public ItemService(
			ItemRepository itemRepository,
			HoldRepository holdRepository,
			ItemSummaryRepository itemSummaryRepository,
			ReservationStrategy reservationStrategy) {
		this.itemRepository = itemRepository;
		this.holdRepository = holdRepository;
		this.itemSummaryRepository = itemSummaryRepository;
		this.reservationStrategy = reservationStrategy;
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

	@Transactional(readOnly = true)
	public List<ItemSummaryResponse> getItems() {
		return itemSummaryRepository.findAll();
	}

	@Transactional(readOnly = true)
	public List<HoldResponse> getHolds(Long itemId, HoldStatus status) {
		if (!itemRepository.existsById(itemId)) {
			throw new ItemNotFoundException(itemId);
		}
		List<Hold> holds = status == null
				? holdRepository.findTop50ByItem_IdOrderByCreatedAtDescIdDesc(itemId)
				: holdRepository.findTop50ByItem_IdAndStatusOrderByCreatedAtDescIdDesc(itemId, status);
		return holds.stream().map(this::toHoldResponse).toList();
	}

	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		return reservationStrategy.createHold(itemId, request);
	}

	private Item findItem(Long itemId) {
		return itemRepository.findById(itemId).orElseThrow(() -> new ItemNotFoundException(itemId));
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
