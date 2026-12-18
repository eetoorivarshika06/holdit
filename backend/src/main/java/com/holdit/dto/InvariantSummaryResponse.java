package com.holdit.dto;

import java.util.List;

public record InvariantSummaryResponse(
		int itemCount,
		int okCount,
		int failedCount,
		boolean ok,
		List<ItemInvariantResponse> items) {

	public InvariantSummaryResponse {
		items = List.copyOf(items);
	}
}
