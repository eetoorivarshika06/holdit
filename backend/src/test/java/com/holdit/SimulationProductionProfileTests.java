package com.holdit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("prod")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SimulationProductionProfileTests extends PostgresIntegrationTest {

	@Autowired
	private TestRestTemplate restTemplate;

	@Test
	void productionProfileHidesSimulationEndpointByDefault() {
		ResponseEntity<String> response = restTemplate.postForEntity(
				"/api/simulations",
				"{\"strategy\":\"NAIVE\",\"threads\":1,\"stock\":1,\"rounds\":1}",
				String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}
}
