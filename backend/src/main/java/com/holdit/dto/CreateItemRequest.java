package com.holdit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateItemRequest(
		@NotBlank @Size(max = 255) String name,
		@PositiveOrZero int totalStock) {
}
