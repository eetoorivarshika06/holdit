package com.holdit.service.strategy;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;

public interface ReservationStrategy {

	HoldResponse createHold(Long itemId, CreateHoldRequest request);
}
