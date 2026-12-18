package com.holdit.dto;

public record BenchmarkResultResponse(
		String strategy,
		String scenario,
		int threads,
		double requestsPerSecond,
		double p50Millis,
		double p95Millis,
		double p99Millis,
		double successfulHolds,
		double soldOutRejections,
		double optimisticGiveUps,
		double errors,
		double oversold,
		boolean invariantPassed,
		int invariantPasses) {
}
