package com.holdit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.ApiErrorResponse;
import com.holdit.dto.BenchmarkResultResponse;
import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.ItemSummaryResponse;
import com.holdit.dto.SimulationRequest;
import com.holdit.dto.SimulationResponse;
import com.holdit.entity.HoldStatus;
import com.holdit.service.HoldConfirmationService;
import com.holdit.service.ItemService;
import com.holdit.service.strategy.PessimisticLockReservationStrategy;
import com.holdit.service.strategy.ReservationStrategyRegistry;
import com.holdit.service.strategy.ReservationStrategyType;
import com.holdit.worker.HoldExpiryWorker;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"holdit.reservation.strategy=NAIVE",
				"spring.datasource.hikari.maximum-pool-size=30"
		})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CatalogSimulationControllerTests extends PostgresIntegrationTest {

	private static final Path RESULTS_FILE = Path.of(
			System.getProperty("java.io.tmpdir"),
			"holdit-benchmark-results-" + UUID.randomUUID() + ".json");

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

	@Autowired
	private ItemService itemService;

	@Autowired
	private HoldConfirmationService holdConfirmationService;

	@Autowired
	private HoldExpiryWorker holdExpiryWorker;

	@Autowired
	private ReservationStrategyRegistry strategyRegistry;

	@DynamicPropertySource
	static void configureBenchmarkResults(DynamicPropertyRegistry registry) {
		registry.add("holdit.benchmark.results-file", () -> RESULTS_FILE.toString());
	}

	@BeforeEach
	void removePreviousBenchmarkFixture() throws IOException {
		Files.deleteIfExists(RESULTS_FILE);
	}

	@AfterAll
	static void removeBenchmarkFixture() throws IOException {
		Files.deleteIfExists(RESULTS_FILE);
	}

	@Test
	void listsItemsWithComputedQuantitiesAndOrderCount() {
		ItemResponse item = createItem(10);
		createHold(item, 2);
		HoldResponse confirmed = createHold(item, 3);
		createHold(item, 4);
		holdConfirmationService.confirm(confirmed.id(), "item-list-" + UUID.randomUUID());
		jdbcTemplate.update(
				"UPDATE holds SET expires_at = NOW() - INTERVAL '1 second' WHERE item_id = ? AND qty = 4",
				item.id());
		assertThat(holdExpiryWorker.expireExpiredHolds()).isEqualTo(1);

		ResponseEntity<ItemSummaryResponse[]> response =
				restTemplate.getForEntity("/api/items", ItemSummaryResponse[].class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getBody()).isNotNull();
		ItemSummaryResponse summary = Arrays.stream(response.getBody())
				.filter(result -> result.id().equals(item.id()))
				.findFirst()
				.orElseThrow();
		assertThat(summary.totalStock()).isEqualTo(10);
		assertThat(summary.available()).isEqualTo(5);
		assertThat(summary.activeHolds()).isEqualTo(2);
		assertThat(summary.confirmedQty()).isEqualTo(3);
		assertThat(summary.expiredQty()).isEqualTo(4);
		assertThat(summary.orders()).isEqualTo(1);
	}

	@Test
	void listsLatestFiftyHoldsAndSupportsStatusFilter() {
		ItemResponse item = createItem(100);
		Long latestActiveHoldId = null;
		for (int index = 1; index <= 55; index++) {
			String userId = "recent-user-" + index;
			String key = "recent-key-" + index + "-" + UUID.randomUUID();
			jdbcTemplate.update("""
					INSERT INTO holds (item_id, user_id, qty, status, expires_at, idempotency_key, created_at)
					VALUES (?, ?, 1, 'ACTIVE', NOW() + INTERVAL '1 hour', ?, NOW() + (? * INTERVAL '1 millisecond'))
					""", item.id(), userId, key, index);
			latestActiveHoldId = jdbcTemplate.queryForObject(
					"SELECT id FROM holds WHERE idempotency_key = ?",
					Long.class,
					key);
		}

		HoldResponse confirmed = createHold(item, 1);
		holdConfirmationService.confirm(confirmed.id(), "recent-confirm-" + UUID.randomUUID());

		ResponseEntity<HoldResponse[]> allHolds = restTemplate.getForEntity(
				"/api/items/" + item.id() + "/holds",
				HoldResponse[].class);
		ResponseEntity<HoldResponse[]> activeHolds = restTemplate.getForEntity(
				"/api/items/" + item.id() + "/holds?status=ACTIVE",
				HoldResponse[].class);
		ResponseEntity<HoldResponse[]> confirmedHolds = restTemplate.getForEntity(
				"/api/items/" + item.id() + "/holds?status=CONFIRMED",
				HoldResponse[].class);
		ResponseEntity<String> invalidStatus = restTemplate.getForEntity(
				"/api/items/" + item.id() + "/holds?status=UNKNOWN",
				String.class);

		assertThat(allHolds.getBody()).hasSize(50);
		assertThat(activeHolds.getBody()).hasSize(50);
		assertThat(activeHolds.getBody()[0].id()).isEqualTo(latestActiveHoldId);
		assertThat(confirmedHolds.getBody()).hasSize(1);
		assertThat(confirmedHolds.getBody()[0].status()).isEqualTo(HoldStatus.CONFIRMED);
		assertThat(invalidStatus.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
	}

	@Test
	void simulationUsesRequestedStrategyAndAggregatesFreshRounds() {
		assertThat(strategyRegistry.get(ReservationStrategyType.PESSIMISTIC_LOCK))
				.isInstanceOf(PessimisticLockReservationStrategy.class);
		SimulationRequest request = new SimulationRequest(
				ReservationStrategyType.PESSIMISTIC_LOCK,
				20,
				1,
				2);

		ResponseEntity<SimulationResponse> response =
				restTemplate.postForEntity("/api/simulations", request, SimulationResponse.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().strategy()).isEqualTo(ReservationStrategyType.PESSIMISTIC_LOCK);
		assertThat(response.getBody().successful()).isEqualTo(2);
		assertThat(response.getBody().rejected()).isEqualTo(38);
		assertThat(response.getBody().gaveUp()).isZero();
		assertThat(response.getBody().oversold()).isZero();
		assertThat(response.getBody().requestsPerSecond()).isPositive();
		assertThat(response.getBody().p95Millis()).isGreaterThanOrEqualTo(0);
		assertThat(response.getBody().invariantOk()).isTrue();
		assertThat(response.getBody().itemId()).isNotNull();
	}

	@Test
	void simulationRejectsThreadAndRoundLimits() {
		ResponseEntity<ApiErrorResponse> tooManyThreads = restTemplate.postForEntity(
				"/api/simulations",
				new SimulationRequest(ReservationStrategyType.NAIVE, 1001, 1, 1),
				ApiErrorResponse.class);
		ResponseEntity<ApiErrorResponse> tooManyRounds = restTemplate.postForEntity(
				"/api/simulations",
				new SimulationRequest(ReservationStrategyType.NAIVE, 1, 1, 11),
				ApiErrorResponse.class);

		assertThat(tooManyThreads.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(tooManyRounds.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
	}

	@Test
	void benchmarkResultsEndpointReturnsEmptyWhenMissingAndReadsLatestFile() throws Exception {
		ResponseEntity<BenchmarkResultResponse[]> missing =
				restTemplate.getForEntity("/api/benchmark/results", BenchmarkResultResponse[].class);
		assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(missing.getBody()).isEmpty();

		BenchmarkResultResponse fixture = new BenchmarkResultResponse(
				"PESSIMISTIC_LOCK",
				"A: hot item, stock 100",
				50,
				123.4,
				4.0,
				9.0,
				10.0,
				50,
				0,
				0,
				0,
				0,
				true,
				5);
		Files.writeString(RESULTS_FILE, new ObjectMapper().writeValueAsString(List.of(fixture)));

		ResponseEntity<BenchmarkResultResponse[]> present =
				restTemplate.getForEntity("/api/benchmark/results", BenchmarkResultResponse[].class);

		assertThat(present.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(present.getBody()).containsExactly(fixture);
	}

	@Test
	void corsAllowsConfiguredViteOriginForApiRequests() {
		HttpHeaders headers = new HttpHeaders();
		headers.setOrigin("http://localhost:5173");
		headers.setAccessControlRequestMethod(HttpMethod.GET);

		ResponseEntity<String> response = restTemplate.exchange(
				"/api/items",
				HttpMethod.OPTIONS,
				new HttpEntity<>(headers),
				String.class);

		assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:5173");
	}

	private ItemResponse createItem(int stock) {
		return itemService.createItem(new CreateItemRequest("api-item-" + UUID.randomUUID(), stock));
	}

	private HoldResponse createHold(ItemResponse item, int qty) {
		return itemService.createHold(
				item.id(),
				new CreateHoldRequest(
						"api-user-" + UUID.randomUUID(),
						qty,
						"api-hold-" + UUID.randomUUID()));
	}
}
