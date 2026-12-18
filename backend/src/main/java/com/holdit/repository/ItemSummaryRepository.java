package com.holdit.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.holdit.dto.ItemSummaryResponse;

@Repository
public class ItemSummaryRepository {

	private static final String QUERY = """
			WITH hold_totals AS (
				SELECT item_id,
					COALESCE(SUM(qty) FILTER (WHERE status = 'ACTIVE'), 0) AS active_qty,
					COALESCE(SUM(qty) FILTER (WHERE status = 'CONFIRMED'), 0) AS confirmed_qty,
					COALESCE(SUM(qty) FILTER (WHERE status = 'EXPIRED'), 0) AS expired_qty
				FROM holds
				GROUP BY item_id
			),
			order_totals AS (
				SELECT h.item_id, COUNT(o.id) AS orders
				FROM holds h
				LEFT JOIN orders o ON o.hold_id = h.id
				GROUP BY h.item_id
			)
			SELECT i.id,
				i.name,
				i.total_stock,
				i.total_stock - COALESCE(h.active_qty, 0) - COALESCE(h.confirmed_qty, 0) AS available,
				COALESCE(h.active_qty, 0) AS active_holds,
				COALESCE(h.confirmed_qty, 0) AS confirmed_qty,
				COALESCE(h.expired_qty, 0) AS expired_qty,
				COALESCE(o.orders, 0) AS orders
			FROM items i
			LEFT JOIN hold_totals h ON h.item_id = i.id
			LEFT JOIN order_totals o ON o.item_id = i.id
			ORDER BY i.id
			""";

	private final JdbcTemplate jdbcTemplate;

	public ItemSummaryRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public List<ItemSummaryResponse> findAll() {
		return jdbcTemplate.query(QUERY, (resultSet, rowNumber) -> new ItemSummaryResponse(
				resultSet.getLong("id"),
				resultSet.getString("name"),
				resultSet.getInt("total_stock"),
				resultSet.getLong("available"),
				resultSet.getLong("active_holds"),
				resultSet.getLong("confirmed_qty"),
				resultSet.getLong("expired_qty"),
				resultSet.getLong("orders")));
	}
}
