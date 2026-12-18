package com.holdit.service;

public class ItemNotFoundException extends RuntimeException {

	public ItemNotFoundException(Long itemId) {
		super("Item with id " + itemId + " was not found.");
	}
}
