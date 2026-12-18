package com.holdit.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "holdit.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class ScheduledHoldExpiry {

	private final HoldExpiryWorker holdExpiryWorker;

	public ScheduledHoldExpiry(HoldExpiryWorker holdExpiryWorker) {
		this.holdExpiryWorker = holdExpiryWorker;
	}

	@Scheduled(fixedDelayString = "${holdit.expiry.interval-ms:5000}")
	public void expireHolds() {
		holdExpiryWorker.expireExpiredHolds();
	}
}
