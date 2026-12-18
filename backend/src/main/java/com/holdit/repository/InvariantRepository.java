package com.holdit.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class InvariantRepository {

	private static final String AGGREGATE_QUERY = """
			WITH hold_totals AS (
				SELECT item_id,
					COALESCE(SUM(qty) FILTER (WHERE status = 'ACTIVE'), 0) AS active_qty,
					COALESCE(SUM(qty) FILTER (WHERE status = 'CONFIRMED'), 0) AS confirmed_qty,
					COALESCE(SUM(qty), 0) AS all_hold_qty,
					COALESCE(SUM(qty) FILTER (WHERE status = 'CONFIRMED'), 0) AS confirmed_hold_qty,
					COALESCE(SUM(qty) FILTER (WHERE status = 'EXPIRED'), 0) AS expired_hold_qty,
					COUNT(*) FILTER (WHERE status = 'ACTIVE' AND expires_at < ?) AS expired_active_count
				FROM holds
				GROUP BY item_id
			),
			event_totals AS (
				SELECT item_id,
					COALESCE(SUM(qty) FILTER (WHERE type = 'HOLD_CREATED'), 0) AS created_event_qty,
					COALESCE(SUM(qty) FILTER (WHERE type = 'HOLD_CONFIRMED'), 0) AS confirmed_event_qty,
					COALESCE(SUM(qty) FILTER (WHERE type = 'HOLD_EXPIRED'), 0) AS expired_event_qty
				FROM stock_events
				GROUP BY item_id
			),
			order_counts AS (
				SELECT hold_id, COUNT(*) AS order_count
				FROM orders
				GROUP BY hold_id
			),
			order_totals AS (
				SELECT h.item_id,
					COUNT(*) FILTER (
						WHERE h.status = 'CONFIRMED' AND COALESCE(o.order_count, 0) <> 1
					) AS confirmed_hold_order_mismatch_count,
					COUNT(*) FILTER (
						WHERE h.status <> 'CONFIRMED' AND COALESCE(o.order_count, 0) > 0
					) AS orders_for_nonconfirmed_count
				FROM holds h
				LEFT JOIN order_counts o ON o.hold_id = h.id
				GROUP BY h.item_id
			)
			SELECT i.id AS item_id,
				i.total_stock,
				COALESCE(h.active_qty, 0) AS active_qty,
				COALESCE(h.confirmed_qty, 0) AS confirmed_qty,
				COALESCE(h.all_hold_qty, 0) AS all_hold_qty,
				COALESCE(h.confirmed_hold_qty, 0) AS confirmed_hold_qty,
				COALESCE(h.expired_hold_qty, 0) AS expired_hold_qty,
				COALESCE(e.created_event_qty, 0) AS created_event_qty,
				COALESCE(e.confirmed_event_qty, 0) AS confirmed_event_qty,
				COALESCE(e.expired_event_qty, 0) AS expired_event_qty,
				COALESCE(o.confirmed_hold_order_mismatch_count, 0) AS confirmed_hold_order_mismatch_count,
				COALESCE(o.orders_for_nonconfirmed_count, 0) AS orders_for_nonconfirmed_count,
				COALESCE(h.expired_active_count, 0) AS expired_active_count
			FROM items i
			LEFT JOIN hold_totals h ON h.item_id = i.id
			LEFT JOIN event_totals e ON e.item_id = i.id
			LEFT JOIN order_totals o ON o.item_id = i.id
			""";

	private static final String ITEM_QUERY = AGGREGATE_QUERY + " WHERE i.id = ?";
	private static final String ALL_ITEMS_QUERY = AGGREGATE_QUERY + " ORDER BY i.id";

	private final JdbcTemplate jdbcTemplate;

	public InvariantRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public Optional<Aggregate> findItemAggregate(Long itemId, Instant now) {
		List<Aggregate> results = jdbcTemplate.query(
				ITEM_QUERY,
				(statement, rowNumber) -> mapAggregate(statement),
				Timestamp.from(now),
				itemId);
		return results.stream().findFirst();
	}

	public List<Aggregate> findAllItemAggregates(Instant now) {
		return jdbcTemplate.query(
				ALL_ITEMS_QUERY,
				(statement, rowNumber) -> mapAggregate(statement),
				Timestamp.from(now));
	}

	private Aggregate mapAggregate(java.sql.ResultSet resultSet) throws java.sql.SQLException {
		return new Aggregate(
				resultSet.getLong("item_id"),
				resultSet.getInt("total_stock"),
				resultSet.getLong("active_qty"),
				resultSet.getLong("confirmed_qty"),
				resultSet.getLong("all_hold_qty"),
				resultSet.getLong("confirmed_hold_qty"),
				resultSet.getLong("expired_hold_qty"),
				resultSet.getLong("created_event_qty"),
				resultSet.getLong("confirmed_event_qty"),
				resultSet.getLong("expired_event_qty"),
				resultSet.getLong("confirmed_hold_order_mismatch_count"),
				resultSet.getLong("orders_for_nonconfirmed_count"),
				resultSet.getLong("expired_active_count"));
	}

	public record Aggregate(
			long itemId,
			int totalStock,
			long activeQty,
			long confirmedQty,
			long allHoldQty,
			long confirmedHoldQty,
			long expiredHoldQty,
			long createdEventQty,
			long confirmedEventQty,
			long expiredEventQty,
			long confirmedHoldOrderMismatchCount,
			long ordersForNonconfirmedCount,
			long expiredActiveCount) {
	}
}
