package com.holdit.controller;

import jakarta.validation.Valid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.holdit.dto.SimulationRequest;
import com.holdit.dto.SimulationResponse;
import com.holdit.service.SimulationService;

@RestController
@RequestMapping("/api/simulations")
@ConditionalOnProperty(name = "holdit.simulation.enabled", havingValue = "true", matchIfMissing = true)
public class SimulationController {

	private final SimulationService simulationService;

	public SimulationController(SimulationService simulationService) {
		this.simulationService = simulationService;
	}

	@PostMapping
	public ResponseEntity<SimulationResponse> runSimulation(@Valid @RequestBody SimulationRequest request) {
		return ResponseEntity.ok(simulationService.run(request));
	}
}
