package com.holdit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateHoldRequest(
		@NotBlank @Size(max = 100) String userId,
		@Positive int qty,
		@NotBlank @Size(max = 100) String idempotencyKey) {
}
