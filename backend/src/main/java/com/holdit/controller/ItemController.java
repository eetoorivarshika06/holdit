package com.holdit.controller;

import jakarta.validation.Valid;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.ItemDetailsResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.ItemSummaryResponse;
import com.holdit.entity.HoldStatus;
import com.holdit.service.ItemService;

@RestController
@RequestMapping("/api/items")
public class ItemController {

	private final ItemService itemService;

	public ItemController(ItemService itemService) {
		this.itemService = itemService;
	}

	@PostMapping
	public ResponseEntity<ItemResponse> createItem(@Valid @RequestBody CreateItemRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(itemService.createItem(request));
	}

	@GetMapping
	public List<ItemSummaryResponse> getItems() {
		return itemService.getItems();
	}

	@GetMapping("/{id}")
	public ItemDetailsResponse getItem(@PathVariable Long id) {
		return itemService.getItem(id);
	}

	@GetMapping("/{id}/holds")
	public List<HoldResponse> getHolds(
			@PathVariable Long id,
			@RequestParam(required = false) HoldStatus status) {
		return itemService.getHolds(id, status);
	}

	@PostMapping("/{id}/holds")
	public ResponseEntity<HoldResponse> createHold(
			@PathVariable Long id,
			@Valid @RequestBody CreateHoldRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(itemService.createHold(id, request));
	}
}
