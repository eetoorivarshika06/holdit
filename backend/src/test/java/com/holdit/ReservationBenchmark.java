package com.holdit;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.BenchmarkResultResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.service.ConcurrencyHarness;
import com.holdit.service.ItemService;

@Testcontainers
class ReservationBenchmark {

	private static final int CONNECTION_POOL_SIZE = 50;
	private static final int WARM_UP_RUNS = 1;
	private static final int MEASURED_RUNS = 5;
	private static final int SPREAD_ITEM_COUNT = 20;

	private static final List<String> STRATEGIES = List.of(
			"NAIVE",
			"PESSIMISTIC_LOCK",
			"OPTIMISTIC_VERSION");

	@Container
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
			.withDatabaseName("holdit_benchmark")
			.withUsername("holdit")
			.withPassword("holdit_benchmark");

	@Test
	void runBenchmarkAndWriteReport() throws Exception {
		OffsetDateTime startedAt = OffsetDateTime.now();
		List<BenchmarkResultResponse> summaries = new ArrayList<>();

		for (String strategy : STRATEGIES) {
			try (ConfigurableApplicationContext context = startApplication(strategy)) {
				ItemService itemService = context.getBean(ItemService.class);
				ConcurrencyHarness harness = context.getBean(ConcurrencyHarness.class);

				for (Scenario scenario : scenarios()) {
					System.out.printf(
							Locale.ROOT,
							"Running %-20s | %-32s | %d threads%n",
							strategy,
							scenario.name(),
							scenario.threadCount());
					harness.runBenchmarkRound(createItems(itemService, scenario), scenario.threadCount());

					List<RunMetrics> measuredRuns = new ArrayList<>(MEASURED_RUNS);
					for (int run = 0; run < MEASURED_RUNS; run++) {
						List<ItemResponse> items = createItems(itemService, scenario);
						measuredRuns.add(toMetrics(
								harness.runBenchmarkRound(items, scenario.threadCount())));
					}
					summaries.add(summarize(strategy, scenario, measuredRuns));
				}
			}
		}

		printTable(summaries);
		Path reportPath = writeReport(startedAt, machineDescription(), summaries);
		Path jsonReportPath = writeJsonReport(summaries);
		System.out.println("Benchmark report written to " + reportPath.toAbsolutePath());
		System.out.println("Benchmark JSON written to " + jsonReportPath.toAbsolutePath());
	}

	private ConfigurableApplicationContext startApplication(String strategy) {
		return new SpringApplicationBuilder(HoldItBackendApplication.class)
				.web(WebApplicationType.NONE)
				.run(
						"--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
						"--spring.datasource.username=" + POSTGRES.getUsername(),
						"--spring.datasource.password=" + POSTGRES.getPassword(),
						"--spring.datasource.hikari.maximum-pool-size=" + CONNECTION_POOL_SIZE,
						"--holdit.reservation.strategy=" + strategy,
						"--holdit.expiry.enabled=false",
						"--spring.main.banner-mode=off",
						"--logging.level.root=WARN");
	}

	private List<Scenario> scenarios() {
		List<Scenario> scenarios = new ArrayList<>();
		for (int stock : List.of(100, 1000)) {
			for (int threadCount : List.of(50, 200, 500)) {
				scenarios.add(new Scenario(
						"A: hot item, stock " + stock,
						1,
						stock,
						threadCount));
			}
		}
		scenarios.add(new Scenario(
				"B: spread, 20 items x 50",
				SPREAD_ITEM_COUNT,
				50,
				500));
		return List.copyOf(scenarios);
	}

	private List<ItemResponse> createItems(ItemService itemService, Scenario scenario) {
		List<ItemResponse> items = new ArrayList<>(scenario.itemCount());
		for (int index = 0; index < scenario.itemCount(); index++) {
			items.add(itemService.createItem(new CreateItemRequest(
					"benchmark-" + UUID.randomUUID(),
					scenario.stockPerItem())));
		}
		return List.copyOf(items);
	}

	private RunMetrics toMetrics(ConcurrencyHarness.BenchmarkResult result) {
		List<Double> latenciesMillis = result.latencyNanos().stream()
				.map(nanos -> nanos / 1_000_000.0)
				.sorted()
				.toList();
		double seconds = result.elapsedNanos() / 1_000_000_000.0;
		double requestsPerSecond = result.latencyNanos().size() / seconds;

		return new RunMetrics(
				requestsPerSecond,
				percentile(latenciesMillis, 0.50),
				percentile(latenciesMillis, 0.95),
				percentile(latenciesMillis, 0.99),
				result.successfulHolds(),
				result.soldOutRejections(),
				result.optimisticGiveUps(),
				result.errors(),
				result.oversold(),
				result.invariantPassed());
	}

	private double percentile(List<Double> sortedValues, double percentile) {
		int index = Math.max(0, (int) Math.ceil(percentile * sortedValues.size()) - 1);
		return sortedValues.get(index);
	}

	private BenchmarkResultResponse summarize(String strategy, Scenario scenario, List<RunMetrics> runs) {
		return new BenchmarkResultResponse(
				strategy,
				scenario.name(),
				scenario.threadCount(),
				median(runs.stream().map(RunMetrics::requestsPerSecond).toList()),
				median(runs.stream().map(RunMetrics::p50Millis).toList()),
				median(runs.stream().map(RunMetrics::p95Millis).toList()),
				median(runs.stream().map(RunMetrics::p99Millis).toList()),
				median(runs.stream().mapToDouble(RunMetrics::successfulHolds).boxed().toList()),
				median(runs.stream().mapToDouble(RunMetrics::soldOutRejections).boxed().toList()),
				median(runs.stream().mapToDouble(RunMetrics::optimisticGiveUps).boxed().toList()),
				median(runs.stream().mapToDouble(RunMetrics::errors).boxed().toList()),
				median(runs.stream().mapToDouble(RunMetrics::oversold).boxed().toList()),
				runs.stream().allMatch(RunMetrics::invariantPassed),
				(int) runs.stream().filter(RunMetrics::invariantPassed).count());
	}

	private double median(List<Double> values) {
		List<Double> sorted = values.stream().sorted().toList();
		int middle = sorted.size() / 2;
		return sorted.size() % 2 == 0
				? (sorted.get(middle - 1) + sorted.get(middle)) / 2.0
				: sorted.get(middle);
	}

	private void printTable(List<BenchmarkResultResponse> summaries) {
		String format = "%-20s | %-32s | %7s | %10s | %9s | %9s | %9s | %8s | %8s | %8s | %6s | %7s | %9s%n";
		System.out.println();
		System.out.printf(
				Locale.ROOT,
				format,
				"Strategy",
				"Scenario",
				"Threads",
				"Req/s",
				"p50 ms",
				"p95 ms",
				"p99 ms",
				"Success",
				"Sold out",
				"Retry giveup",
				"Errors",
				"Oversold",
				"Invariant");
		System.out.println("-".repeat(165));
		for (BenchmarkResultResponse summary : summaries) {
			System.out.printf(
					Locale.ROOT,
					format,
					summary.strategy(),
					summary.scenario(),
					summary.threads(),
					String.format(Locale.ROOT, "%.2f", summary.requestsPerSecond()),
					String.format(Locale.ROOT, "%.2f", summary.p50Millis()),
					String.format(Locale.ROOT, "%.2f", summary.p95Millis()),
					String.format(Locale.ROOT, "%.2f", summary.p99Millis()),
					formatCount(summary.successfulHolds()),
					formatCount(summary.soldOutRejections()),
					formatCount(summary.optimisticGiveUps()),
					formatCount(summary.errors()),
					formatCount(summary.oversold()),
					invariantText(summary));
		}
	}

	private Path writeReport(
			OffsetDateTime startedAt,
			String machine,
			List<BenchmarkResultResponse> summaries) throws IOException {
		StringBuilder markdown = new StringBuilder();
		markdown.append("# HoldIt reservation benchmark\n\n")
				.append("**Date:** ").append(startedAt.toLocalDate()).append('\n')
				.append("**Java:** ").append(System.getProperty("java.version")).append('\n')
				.append("**Machine:** ").append(machine).append('\n')
				.append("**Database:** PostgreSQL 16 via Testcontainers\n")
				.append("**Connection pool:** ").append(CONNECTION_POOL_SIZE)
				.append(" Hikari connections for every strategy. The shared size keeps the comparison fair ")
				.append("and provides bounded database concurrency even for the 500-thread cases.\n")
				.append("**Runs:** ").append(WARM_UP_RUNS).append(" warm-up (discarded), ")
				.append(MEASURED_RUNS).append(" measured runs per strategy and scenario. Values below are medians ")
				.append("of the measured runs; latency percentiles use nearest-rank per run.\n\n")
				.append("## Results\n\n")
				.append("| Strategy | Scenario | Threads | Requests/s | p50 ms | p95 ms | p99 ms | Successful holds | ")
				.append("Sold-out rejections | Optimistic gave up | Errors | Oversold | Invariant |\n")
				.append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|\n");

		for (BenchmarkResultResponse summary : summaries) {
			markdown.append("| ").append(summary.strategy())
					.append(" | ").append(summary.scenario())
					.append(" | ").append(summary.threads())
					.append(" | ").append(String.format(Locale.ROOT, "%.2f", summary.requestsPerSecond()))
					.append(" | ").append(String.format(Locale.ROOT, "%.2f", summary.p50Millis()))
					.append(" | ").append(String.format(Locale.ROOT, "%.2f", summary.p95Millis()))
					.append(" | ").append(String.format(Locale.ROOT, "%.2f", summary.p99Millis()))
					.append(" | ").append(formatCount(summary.successfulHolds()))
					.append(" | ").append(formatCount(summary.soldOutRejections()))
					.append(" | ").append(formatCount(summary.optimisticGiveUps()))
					.append(" | ").append(formatCount(summary.errors()))
					.append(" | ").append(formatCount(summary.oversold()))
					.append(" | ").append(invariantText(summary))
					.append(" |\n");
		}

		markdown.append("\n## How to read this\n\n")
				.append("These results are relative comparisons between strategies using the same workload, ")
				.append("database image, and connection-pool size. They were run on a laptop, not a production ")
				.append("server, and will vary with machine load, database timing, and run-to-run scheduling. ")
				.append("A higher requests-per-second number means more completed requests per second; latency ")
				.append("percentiles show how long requests took, including time waiting for a database connection. ")
				.append("Sold-out requests are expected when capacity is reached. Optimistic retries that give up ")
				.append("are reported separately from unexpected errors. Oversold is calculated from persisted ")
				.append("reserved quantities, and the invariant column reports whether all checked rules passed.\n");

		Path reportPath = reportPath("benchmark.md");
		Files.createDirectories(reportPath.getParent());
		Files.writeString(reportPath, markdown.toString());
		return reportPath;
	}

	private Path writeJsonReport(List<BenchmarkResultResponse> summaries) throws IOException {
		Path reportPath = reportPath("benchmark.json");
		Files.createDirectories(reportPath.getParent());
		new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(reportPath.toFile(), summaries);
		return reportPath;
	}

	private Path reportPath(String fileName) {
		Path workingDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath();
		Path repositoryRoot = workingDirectory.getFileName().toString().equalsIgnoreCase("backend")
				? workingDirectory.getParent()
				: workingDirectory;
		return repositoryRoot.resolve("docs").resolve(fileName);
	}

	private String machineDescription() throws IOException, InterruptedException {
		String cpuModel = System.getenv("PROCESSOR_IDENTIFIER");
		if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows")) {
			Process process = new ProcessBuilder(
					"powershell.exe",
					"-NoProfile",
					"-NonInteractive",
					"-Command",
					"(Get-CimInstance Win32_Processor | Select-Object -ExpandProperty Name) -join ', '")
					.redirectErrorStream(true)
					.start();
			boolean finished = process.waitFor(10, TimeUnit.SECONDS);
			if (finished && process.exitValue() == 0) {
				String detectedModel = new String(process.getInputStream().readAllBytes()).trim();
				if (!detectedModel.isBlank()) {
					cpuModel = detectedModel;
				}
			} else if (!finished) {
				process.destroyForcibly();
			}
		}

		String cpu = cpuModel == null || cpuModel.isBlank() ? "Unavailable" : cpuModel.trim();
		String ram = "Unavailable";
		java.lang.management.OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
		if (bean instanceof com.sun.management.OperatingSystemMXBean operatingSystem) {
			double totalRamGb = operatingSystem.getTotalMemorySize() / (1024.0 * 1024 * 1024);
			ram = String.format(Locale.ROOT, "%.2f GB", totalRamGb);
		}
		return cpu + "; " + Runtime.getRuntime().availableProcessors() + " logical processors; " + ram + " RAM";
	}

	private String formatCount(double value) {
		return String.format(Locale.ROOT, "%.0f", value);
	}

	private String invariantText(BenchmarkResultResponse summary) {
		return summary.invariantPassed()
				? "PASS"
				: "FAIL (" + summary.invariantPasses() + "/" + MEASURED_RUNS + ")";
	}

	private record Scenario(String name, int itemCount, int stockPerItem, int threadCount) {
	}

	private record RunMetrics(
			double requestsPerSecond,
			double p50Millis,
			double p95Millis,
			double p99Millis,
			int successfulHolds,
			int soldOutRejections,
			int optimisticGiveUps,
			int errors,
			long oversold,
			boolean invariantPassed) {
	}

}
