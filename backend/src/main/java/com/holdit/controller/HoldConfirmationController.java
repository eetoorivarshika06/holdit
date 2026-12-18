package com.holdit.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.holdit.dto.OrderResponse;
import com.holdit.service.HoldConfirmationService;
import com.holdit.service.InvalidConfirmationRequestException;
import com.holdit.service.OrderConfirmationResult;

@RestController
@RequestMapping("/api/holds")
public class HoldConfirmationController {

	private final HoldConfirmationService holdConfirmationService;

	public HoldConfirmationController(HoldConfirmationService holdConfirmationService) {
		this.holdConfirmationService = holdConfirmationService;
	}

	@PostMapping("/{holdId}/confirm")
	public ResponseEntity<OrderResponse> confirm(
			@PathVariable Long holdId,
			@RequestHeader("Idempotency-Key") String idempotencyKey) {
		if (idempotencyKey.isBlank()) {
			throw new InvalidConfirmationRequestException("Idempotency-Key header must not be blank.");
		}
		if (idempotencyKey.length() > 100) {
			throw new InvalidConfirmationRequestException("Idempotency-Key header must be at most 100 characters.");
		}

		OrderConfirmationResult result = holdConfirmationService.confirm(holdId, idempotencyKey);
		HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(result.order());
	}
}
