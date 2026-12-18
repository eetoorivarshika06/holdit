package com.holdit.service;

public class OptimisticRetryExhaustedException extends RuntimeException {

	public OptimisticRetryExhaustedException(int attempts) {
		super("Reservation could not complete after " + attempts + " concurrent retries. Please retry.");
	}

	public OptimisticRetryExhaustedException(String message, InterruptedException cause) {
		super(message, cause);
	}
}
