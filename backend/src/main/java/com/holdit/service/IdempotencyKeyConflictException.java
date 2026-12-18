package com.holdit.service;

public class IdempotencyKeyConflictException extends RuntimeException {

	public IdempotencyKeyConflictException() {
		super("idempotencyKey has already been used.");
	}

	public IdempotencyKeyConflictException(String message) {
		super(message);
	}
}
