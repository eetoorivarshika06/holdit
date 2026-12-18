package com.holdit.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.dto.InvariantSummaryResponse;
import com.holdit.dto.InvariantViolation;
import com.holdit.dto.ItemInvariantResponse;
import com.holdit.repository.InvariantRepository;
import com.holdit.repository.InvariantRepository.Aggregate;

@Service
public class InvariantService {

	public static final String NO_OVERSELL = "NO_OVERSELL";
	public static final String HOLD_CREATED_EVENTS_MATCH_HOLDS = "HOLD_CREATED_EVENTS_MATCH_HOLDS";
	public static final String HOLD_CONFIRMED_EVENTS_MATCH_CONFIRMED_HOLDS =
			"HOLD_CONFIRMED_EVENTS_MATCH_CONFIRMED_HOLDS";
	public static final String HOLD_EXPIRED_EVENTS_MATCH_EXPIRED_HOLDS = "HOLD_EXPIRED_EVENTS_MATCH_EXPIRED_HOLDS";
	public static final String CONFIRMED_HOLDS_HAVE_EXACTLY_ONE_ORDER = "CONFIRMED_HOLDS_HAVE_EXACTLY_ONE_ORDER";
	public static final String ORDERS_ONLY_REFERENCE_CONFIRMED_HOLDS = "ORDERS_ONLY_REFERENCE_CONFIRMED_HOLDS";

	private final InvariantRepository invariantRepository;
	private final Clock clock;

	public InvariantService(InvariantRepository invariantRepository, Clock clock) {
		this.invariantRepository = invariantRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public ItemInvariantResponse checkItem(Long itemId) {
		Aggregate aggregate = invariantRepository.findItemAggregate(itemId, clock.instant())
				.orElseThrow(() -> new ItemNotFoundException(itemId));
		return evaluate(aggregate);
	}

	@Transactional(readOnly = true)
	public InvariantSummaryResponse checkAllItems() {
		Instant now = clock.instant();
		List<ItemInvariantResponse> items = invariantRepository.findAllItemAggregates(now).stream()
				.map(this::evaluate)
				.toList();
		int okCount = (int) items.stream().filter(ItemInvariantResponse::ok).count();
		int failedCount = items.size() - okCount;
		return new InvariantSummaryResponse(items.size(), okCount, failedCount, failedCount == 0, items);
	}

	private ItemInvariantResponse evaluate(Aggregate aggregate) {
		List<InvariantViolation> violations = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		long reservedQty = aggregate.activeQty() + aggregate.confirmedQty();

		if (reservedQty > aggregate.totalStock()) {
			violations.add(new InvariantViolation(
					NO_OVERSELL,
					"active + confirmed <= " + aggregate.totalStock(),
					Long.toString(reservedQty),
					"Active and confirmed hold quantities exceed total stock."));
		}
		addQuantityMismatch(
				violations,
				HOLD_CREATED_EVENTS_MATCH_HOLDS,
				"All hold quantity",
				aggregate.allHoldQty(),
				aggregate.createdEventQty());
		addQuantityMismatch(
				violations,
				HOLD_CONFIRMED_EVENTS_MATCH_CONFIRMED_HOLDS,
				"Confirmed hold quantity",
				aggregate.confirmedHoldQty(),
				aggregate.confirmedEventQty());
		addQuantityMismatch(
				violations,
				HOLD_EXPIRED_EVENTS_MATCH_EXPIRED_HOLDS,
				"Expired hold quantity",
				aggregate.expiredHoldQty(),
				aggregate.expiredEventQty());

		if (aggregate.confirmedHoldOrderMismatchCount() > 0) {
			violations.add(new InvariantViolation(
					CONFIRMED_HOLDS_HAVE_EXACTLY_ONE_ORDER,
					"0 confirmed holds missing exactly one order",
					Long.toString(aggregate.confirmedHoldOrderMismatchCount()),
					"Every confirmed hold must have exactly one order."));
		}
		if (aggregate.ordersForNonconfirmedCount() > 0) {
			violations.add(new InvariantViolation(
					ORDERS_ONLY_REFERENCE_CONFIRMED_HOLDS,
					"0 orders for non-confirmed holds",
					Long.toString(aggregate.ordersForNonconfirmedCount()),
					"An order references a hold that is not confirmed."));
		}
		if (aggregate.expiredActiveCount() > 0) {
			warnings.add(aggregate.expiredActiveCount()
					+ " ACTIVE hold(s) have an expires_at value in the past.");
		}

		return new ItemInvariantResponse(aggregate.itemId(), violations.isEmpty(), violations, warnings);
	}

	private void addQuantityMismatch(
			List<InvariantViolation> violations,
			String rule,
			String quantityName,
			long expected,
			long actual) {
		if (expected != actual) {
			violations.add(new InvariantViolation(
					rule,
					quantityName + " = " + expected,
					Long.toString(actual),
					"Stock event quantity does not match " + quantityName.toLowerCase() + "."));
		}
	}
}
