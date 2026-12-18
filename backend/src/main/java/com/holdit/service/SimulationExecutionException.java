package com.holdit.service;

public class SimulationExecutionException extends RuntimeException {

	public SimulationExecutionException(String message) {
		super(message);
	}

	public SimulationExecutionException(String message, Throwable cause) {
		super(message, cause);
	}
}
