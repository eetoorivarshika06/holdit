package com.holdit.service;

public class InsufficientStockException extends RuntimeException {

	public InsufficientStockException(int requested, long available) {
		super("Insufficient available stock: requested " + requested + ", available " + available + ".");
	}
}
