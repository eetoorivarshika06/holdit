package com.holdit.dto;

public record ItemSummaryResponse(
		Long id,
		String name,
		int totalStock,
		long available,
		long activeHolds,
		long confirmedQty,
		long expiredQty,
		long orders) {
}
