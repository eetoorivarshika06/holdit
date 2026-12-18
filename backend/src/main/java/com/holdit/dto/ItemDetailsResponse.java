package com.holdit.dto;

public record ItemDetailsResponse(
		Long id,
		String name,
		int totalStock,
		long activeHolds,
		long confirmedQty,
		long available) {
}
