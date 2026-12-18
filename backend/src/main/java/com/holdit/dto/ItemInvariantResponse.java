package com.holdit.dto;

import java.util.List;

public record ItemInvariantResponse(
		Long itemId,
		boolean ok,
		List<InvariantViolation> violations,
		List<String> warnings) {

	public ItemInvariantResponse {
		violations = List.copyOf(violations);
		warnings = List.copyOf(warnings);
	}
}
