package com.holdit.dto;

import java.time.Instant;

import com.holdit.entity.HoldStatus;

public record HoldResponse(
		Long id,
		Long itemId,
		String userId,
		int qty,
		HoldStatus status,
		Instant expiresAt,
		String idempotencyKey,
		Instant createdAt) {
}
