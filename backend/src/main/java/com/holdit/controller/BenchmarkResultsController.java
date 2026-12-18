package com.holdit.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.holdit.dto.BenchmarkResultResponse;
import com.holdit.service.BenchmarkResultsService;

@RestController
@RequestMapping("/api/benchmark/results")
public class BenchmarkResultsController {

	private final BenchmarkResultsService benchmarkResultsService;

	public BenchmarkResultsController(BenchmarkResultsService benchmarkResultsService) {
		this.benchmarkResultsService = benchmarkResultsService;
	}

	@GetMapping
	public List<BenchmarkResultResponse> getLatestResults() {
		return benchmarkResultsService.getLatestResults();
	}
}
