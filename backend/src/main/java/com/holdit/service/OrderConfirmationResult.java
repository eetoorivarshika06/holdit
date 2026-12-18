package com.holdit.service;

import com.holdit.dto.OrderResponse;

public record OrderConfirmationResult(OrderResponse order, boolean created) {
}
