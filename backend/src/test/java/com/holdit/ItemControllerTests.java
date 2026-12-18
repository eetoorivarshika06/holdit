package com.holdit;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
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
import com.holdit.repository.StockEventRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ItemControllerTests extends PostgresIntegrationTest {

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private StockEventRepository stockEventRepository;

	@Test
	void createsItemAndHoldUpdatesAvailableStockAndRecordsEvent() {
		String uniqueName = "item-" + UUID.randomUUID();
		long previousEventCount = stockEventRepository.count();
		ResponseEntity<ItemResponse> createItem = restTemplate.postForEntity(
				"/api/items",
				new CreateItemRequest(uniqueName, 5),
				ItemResponse.class);

		assertThat(createItem.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		ItemResponse item = createItem.getBody();
		assertThat(item).isNotNull();

		String idempotencyKey = UUID.randomUUID().toString();
		ResponseEntity<HoldResponse> createHold = restTemplate.postForEntity(
				"/api/items/" + item.id() + "/holds",
				new CreateHoldRequest("user-1", 2, idempotencyKey),
				HoldResponse.class);

		assertThat(createHold.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(createHold.getBody()).isNotNull();
		assertThat(createHold.getBody().status()).hasToString("ACTIVE");
		assertThat(createHold.getBody().expiresAt()).isAfter(java.time.Instant.now());
		assertThat(stockEventRepository.count()).isEqualTo(previousEventCount + 1);

		ResponseEntity<ItemDetailsResponse> getItem = restTemplate.getForEntity(
				"/api/items/" + item.id(),
				ItemDetailsResponse.class);
		assertThat(getItem.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(getItem.getBody()).isEqualTo(new ItemDetailsResponse(item.id(), uniqueName, 5, 2, 0, 3));

		ResponseEntity<ApiErrorResponse> overStock = restTemplate.postForEntity(
				"/api/items/" + item.id() + "/holds",
				new CreateHoldRequest("user-2", 4, UUID.randomUUID().toString()),
				ApiErrorResponse.class);
		assertThat(overStock.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(overStock.getBody()).isNotNull();
		assertThat(overStock.getBody().message()).contains("requested 4, available 3");

		ResponseEntity<ApiErrorResponse> duplicateKey = restTemplate.postForEntity(
				"/api/items/" + item.id() + "/holds",
				new CreateHoldRequest("user-2", 1, idempotencyKey),
				ApiErrorResponse.class);
		assertThat(duplicateKey.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(duplicateKey.getBody()).isNotNull();
		assertThat(duplicateKey.getBody().message()).contains("idempotencyKey");
	}

	@Test
	void rejectsInvalidHoldInputWithBadRequest() {
		ResponseEntity<ApiErrorResponse> response = restTemplate.postForEntity(
				"/api/items/1/holds",
				new CreateHoldRequest(" ", 0, "key"),
				ApiErrorResponse.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().message()).contains("userId", "qty");
	}
}
