package com.holdit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import org.testcontainers.junit.jupiter.Testcontainers;

import com.holdit.dto.ApiErrorResponse;
import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.CreateItemRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.dto.ItemDetailsResponse;
import com.holdit.dto.ItemResponse;
import com.holdit.dto.OrderResponse;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;
import com.holdit.entity.Item;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.ItemRepository;
import com.holdit.repository.OrderRepository;
import com.holdit.repository.StockEventRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.datasource.hikari.maximum-pool-size=30")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HoldConfirmationControllerTests extends PostgresIntegrationTest {

	private static final int CONFIRMATION_THREADS = 20;

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private ItemRepository itemRepository;

	@Autowired
	private HoldRepository holdRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private StockEventRepository stockEventRepository;

	@Test
	void confirmsHoldCreatesOrderAndUpdatesAvailableStock() {
		CreatedHold created = createHold(5, 2);
		String key = UUID.randomUUID().toString();

		ResponseEntity<OrderResponse> response = confirm(created.hold().id(), key);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().holdId()).isEqualTo(created.hold().id());
		assertThat(response.getBody().idempotencyKey()).isEqualTo(key);
		assertThat(holdRepository.findById(created.hold().id()).orElseThrow().getStatus())
				.isEqualTo(HoldStatus.CONFIRMED);
		assertThat(orderRepository.countByHold_Id(created.hold().id())).isEqualTo(1);
		assertThat(stockEventRepository.countByItem_IdAndType(
				created.item().id(),
				StockEventType.HOLD_CONFIRMED)).isEqualTo(1);

		ResponseEntity<ItemDetailsResponse> itemResponse = restTemplate.getForEntity(
				"/api/items/" + created.item().id(),
				ItemDetailsResponse.class);
		assertThat(itemResponse.getBody())
				.isEqualTo(new ItemDetailsResponse(created.item().id(), created.item().name(), 5, 0, 2, 3));
	}

	@Test
	void sequentialDoubleClickReturnsTheSameOrder() {
		CreatedHold created = createHold(5, 1);
		String key = UUID.randomUUID().toString();

		ResponseEntity<OrderResponse> first = confirm(created.hold().id(), key);
		ResponseEntity<OrderResponse> second = confirm(created.hold().id(), key);

		assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(first.getBody()).isNotNull();
		assertThat(second.getBody()).isNotNull();
		assertThat(second.getBody().id()).isEqualTo(first.getBody().id());
		assertThat(orderRepository.countByHold_Id(created.hold().id())).isEqualTo(1);
		assertThat(stockEventRepository.countByItem_IdAndType(
				created.item().id(),
				StockEventType.HOLD_CONFIRMED)).isEqualTo(1);
	}

	@Test
	void concurrentDoubleClickCreatesOneOrderAndReturnsItsIdToEveryCaller() throws Exception {
		CreatedHold created = createHold(5, 1);
		String key = UUID.randomUUID().toString();
		ExecutorService executor = Executors.newFixedThreadPool(CONFIRMATION_THREADS);
		CountDownLatch ready = new CountDownLatch(CONFIRMATION_THREADS);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<ResponseEntity<OrderResponse>>> futures = new ArrayList<>(CONFIRMATION_THREADS);

		try {
			for (int i = 0; i < CONFIRMATION_THREADS; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					if (!start.await(10, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Timed out waiting for the confirmation start gate.");
					}
					return confirm(created.hold().id(), key);
				}));
			}

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			List<Long> orderIds = new ArrayList<>(CONFIRMATION_THREADS);
			int createdResponses = 0;
			int existingResponses = 0;
			for (Future<ResponseEntity<OrderResponse>> future : futures) {
				ResponseEntity<OrderResponse> response = future.get(30, TimeUnit.SECONDS);
				assertThat(response.getBody()).isNotNull();
				orderIds.add(response.getBody().id());
				if (response.getStatusCode() == HttpStatus.CREATED) {
					createdResponses++;
				} else if (response.getStatusCode() == HttpStatus.OK) {
					existingResponses++;
				} else {
					throw new AssertionError("Unexpected confirmation status: " + response.getStatusCode());
				}
			}

			assertThat(createdResponses).isEqualTo(1);
			assertThat(existingResponses).isEqualTo(CONFIRMATION_THREADS - 1);
			assertThat(orderIds).containsOnly(orderIds.get(0));
			assertThat(orderRepository.countByHold_Id(created.hold().id())).isEqualTo(1);
			assertThat(stockEventRepository.countByItem_IdAndType(
					created.item().id(),
					StockEventType.HOLD_CONFIRMED)).isEqualTo(1);
		} finally {
			start.countDown();
			executor.shutdownNow();
			assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
		}
	}

	@Test
	void differentKeyForConfirmedHoldReturnsConflict() {
		CreatedHold created = createHold(3, 1);
		confirm(created.hold().id(), UUID.randomUUID().toString());

		ResponseEntity<ApiErrorResponse> response = confirmForError(
				created.hold().id(),
				UUID.randomUUID().toString());

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().message()).contains("already been confirmed");
		assertThat(orderRepository.countByHold_Id(created.hold().id())).isEqualTo(1);
	}

	@Test
	void expiredHoldsAreRejectedWithoutCreatingOrders() {
		Hold expiredStatus = createExpiredHold(HoldStatus.EXPIRED, Instant.now().plusSeconds(60));
		Hold expiredTime = createExpiredHold(HoldStatus.ACTIVE, Instant.now().minusSeconds(60));

		for (Hold hold : List.of(expiredStatus, expiredTime)) {
			ResponseEntity<ApiErrorResponse> response = confirmForError(hold.getId(), UUID.randomUUID().toString());
			assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
			assertThat(response.getBody()).isNotNull();
			assertThat(response.getBody().message()).contains("expired");
			assertThat(orderRepository.countByHold_Id(hold.getId())).isZero();
		}
	}

	@Test
	void missingOrBlankIdempotencyHeaderReturnsBadRequest() {
		ResponseEntity<ApiErrorResponse> missing = restTemplate.exchange(
				"/api/holds/1/confirm",
				HttpMethod.POST,
				new HttpEntity<>(new HttpHeaders()),
				ApiErrorResponse.class);

		HttpHeaders blankHeaders = new HttpHeaders();
		blankHeaders.set("Idempotency-Key", " ");
		ResponseEntity<ApiErrorResponse> blank = restTemplate.exchange(
				"/api/holds/1/confirm",
				HttpMethod.POST,
				new HttpEntity<>(blankHeaders),
				ApiErrorResponse.class);

		assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(blank.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(blank.getBody()).isNotNull();
		assertThat(blank.getBody().message()).contains("must not be blank");
	}

	@Test
	void unknownHoldReturnsNotFound() {
		ResponseEntity<ApiErrorResponse> response = confirmForError(Long.MAX_VALUE, UUID.randomUUID().toString());

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().message()).contains("was not found");
	}

	private CreatedHold createHold(int totalStock, int qty) {
		ItemResponse item = restTemplate.postForObject(
				"/api/items",
				new CreateItemRequest("confirm-item-" + UUID.randomUUID(), totalStock),
				ItemResponse.class);
		assertThat(item).isNotNull();
		HoldResponse hold = restTemplate.postForObject(
				"/api/items/" + item.id() + "/holds",
				new CreateHoldRequest("confirm-user-" + UUID.randomUUID(), qty, UUID.randomUUID().toString()),
				HoldResponse.class);
		assertThat(hold).isNotNull();
		return new CreatedHold(item, hold);
	}

	private Hold createExpiredHold(HoldStatus status, Instant expiresAt) {
		Item item = itemRepository.saveAndFlush(new Item("expired-item-" + UUID.randomUUID(), 2));
		return holdRepository.saveAndFlush(new Hold(
				item,
				"expired-user-" + UUID.randomUUID(),
				1,
				status,
				expiresAt,
				"expired-hold-" + UUID.randomUUID()));
	}

	private ResponseEntity<OrderResponse> confirm(Long holdId, String idempotencyKey) {
		HttpHeaders headers = new HttpHeaders();
		headers.set("Idempotency-Key", idempotencyKey);
		return restTemplate.exchange(
				"/api/holds/" + holdId + "/confirm",
				HttpMethod.POST,
				new HttpEntity<>(headers),
				OrderResponse.class);
	}

	private ResponseEntity<ApiErrorResponse> confirmForError(Long holdId, String idempotencyKey) {
		HttpHeaders headers = new HttpHeaders();
		headers.set("Idempotency-Key", idempotencyKey);
		return restTemplate.exchange(
				"/api/holds/" + holdId + "/confirm",
				HttpMethod.POST,
				new HttpEntity<>(headers),
				ApiErrorResponse.class);
	}

	private record CreatedHold(ItemResponse item, HoldResponse hold) {
	}
}
