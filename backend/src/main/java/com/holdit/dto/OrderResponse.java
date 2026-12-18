package com.holdit.dto;

import java.time.Instant;

public record OrderResponse(Long id, Long holdId, String idempotencyKey, Instant createdAt) {
}
