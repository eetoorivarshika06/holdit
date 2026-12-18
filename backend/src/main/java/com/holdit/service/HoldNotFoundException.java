package com.holdit.service;

public class HoldNotFoundException extends RuntimeException {

	public HoldNotFoundException(Long holdId) {
		super("Hold with id " + holdId + " was not found.");
	}
}
