package com.holdit.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.holdit.dto.InvariantSummaryResponse;
import com.holdit.dto.ItemInvariantResponse;
import com.holdit.service.InvariantService;

@RestController
@RequestMapping("/api")
public class InvariantController {

	private final InvariantService invariantService;

	public InvariantController(InvariantService invariantService) {
		this.invariantService = invariantService;
	}

	@GetMapping("/items/{id}/invariant")
	public ItemInvariantResponse checkItem(@PathVariable Long id) {
		return invariantService.checkItem(id);
	}

	@GetMapping("/invariants")
	public InvariantSummaryResponse checkAllItems() {
		return invariantService.checkAllItems();
	}
}
