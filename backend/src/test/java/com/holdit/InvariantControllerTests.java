package com.holdit;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.ApiErrorResponse;
import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.InvariantSummaryResponse;
import com.holdit.dto.ItemInvariantResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.service.HoldConfirmationService;
import com.holdit.service.InvariantService;
import com.holdit.service.ItemService;
import com.holdit.worker.HoldExpiryWorker;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InvariantControllerTests extends PostgresIntegrationTest {

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ItemService itemService;

	@Autowired
	private HoldConfirmationService holdConfirmationService;

	@Autowired
	private HoldExpiryWorker holdExpiryWorker;

	@Autowired
	private InvariantService invariantService;

	@Test
	void healthyItemWithActiveConfirmedAndExpiredHoldsPassesAllChecks() {
		ItemResponse item = createItem(10);
		HoldResponse active = createHold(item, 2);
		HoldResponse confirmed = createHold(item, 3);
		HoldResponse expired = createHold(item, 4);
		holdConfirmationService.confirm(confirmed.id(), "confirm-" + UUID.randomUUID());
		jdbcTemplate.update(
				"UPDATE holds SET expires_at = NOW() - INTERVAL '1 second' WHERE id = ?",
				expired.id());
		assertThat(holdExpiryWorker.expireExpiredHolds()).isEqualTo(1);

		ResponseEntity<ItemInvariantResponse> response = restTemplate.getForEntity(
				"/api/items/" + item.id() + "/invariant",
				ItemInvariantResponse.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().itemId()).isEqualTo(item.id());
		assertThat(response.getBody().ok()).isTrue();
		assertThat(response.getBody().violations()).isEmpty();
		assertThat(response.getBody().warnings()).isEmpty();

		ResponseEntity<InvariantSummaryResponse> summaryResponse =
				restTemplate.getForEntity("/api/invariants", InvariantSummaryResponse.class);
		assertThat(summaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(summaryResponse.getBody()).isNotNull();
		assertThat(summaryResponse.getBody().items())
				.anyMatch(itemResult -> itemResult.itemId().equals(item.id()) && itemResult.ok());
		assertThat(summaryResponse.getBody().itemCount())
				.isEqualTo(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM items", Integer.class));
		assertThat(summaryResponse.getBody().ok())
				.isEqualTo(summaryResponse.getBody().failedCount() == 0);

		assertThat(active.id()).isNotEqualTo(confirmed.id()).isNotEqualTo(expired.id());
	}

	@Test
	void missingItemReturnsNotFound() {
		ResponseEntity<ApiErrorResponse> response = restTemplate.getForEntity(
				"/api/items/" + Long.MAX_VALUE + "/invariant",
				ApiErrorResponse.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().message()).contains("was not found");
	}

	@Test
	void expiredActiveHoldIsReportedAsWarningNotViolation() {
		ItemResponse item = createItem(5);
		HoldResponse hold = createHold(item, 1);
		jdbcTemplate.update(
				"UPDATE holds SET expires_at = NOW() - INTERVAL '1 second' WHERE id = ?",
				hold.id());

		ItemInvariantResponse result = invariantService.checkItem(item.id());

		assertThat(result.ok()).isTrue();
		assertThat(result.violations()).isEmpty();
		assertThat(result.warnings()).hasSize(1);
		assertThat(result.warnings().get(0)).contains("ACTIVE hold(s)");
	}

	@Test
	void missingHoldCreatedEventIsReportedByItsRule() {
		ItemResponse item = createItem(5);
		jdbcTemplate.update("""
				INSERT INTO holds (item_id, user_id, qty, status, expires_at, idempotency_key)
				VALUES (?, ?, 1, 'ACTIVE', NOW() + INTERVAL '5 minutes', ?)
				""", item.id(), "orphan-event-user", "orphan-event-" + UUID.randomUUID());

		ItemInvariantResponse result = invariantService.checkItem(item.id());

		assertThat(result.ok()).isFalse();
		assertThat(result.violations())
				.hasSize(1)
				.anyMatch(violation -> violation.rule().equals(InvariantService.HOLD_CREATED_EVENTS_MATCH_HOLDS));
	}

	@Test
	void orderForActiveHoldIsReportedByItsRule() {
		ItemResponse item = createItem(5);
		HoldResponse active = createHold(item, 1);
		jdbcTemplate.update(
				"INSERT INTO orders (hold_id, idempotency_key) VALUES (?, ?)",
				active.id(),
				"invalid-order-" + UUID.randomUUID());

		ItemInvariantResponse result = invariantService.checkItem(item.id());

		assertThat(result.ok()).isFalse();
		assertThat(result.violations())
				.hasSize(1)
				.anyMatch(violation -> violation.rule().equals(InvariantService.ORDERS_ONLY_REFERENCE_CONFIRMED_HOLDS));
	}

	private ItemResponse createItem(int totalStock) {
		return itemService.createItem(
				new CreateItemRequest("invariant-item-" + UUID.randomUUID(), totalStock));
	}

	private HoldResponse createHold(ItemResponse item, int qty) {
		return itemService.createHold(
				item.id(),
				new CreateHoldRequest(
						"invariant-user-" + UUID.randomUUID(),
						qty,
						"invariant-hold-" + UUID.randomUUID()));
	}
}
