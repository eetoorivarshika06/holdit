package com.holdit.worker;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.holdit.entity.Hold;
import com.holdit.entity.StockEvent;
import com.holdit.entity.StockEventType;
import com.holdit.repository.HoldRepository;
import com.holdit.repository.StockEventRepository;

@Component
public class HoldExpiryWorker {

	private static final Logger LOGGER = LoggerFactory.getLogger(HoldExpiryWorker.class);
	private static final int BATCH_SIZE = 100;

	private final HoldRepository holdRepository;
	private final StockEventRepository stockEventRepository;
	private final Clock clock;

	public HoldExpiryWorker(
			HoldRepository holdRepository,
			StockEventRepository stockEventRepository,
			Clock clock) {
		this.holdRepository = holdRepository;
		this.stockEventRepository = stockEventRepository;
		this.clock = clock;
	}

	@Transactional
	public int expireExpiredHolds() {
		Instant now = clock.instant();
		int expiredCount = 0;
		List<Hold> candidates;

		do {
			candidates = holdRepository.findExpiredActiveForUpdate(now, BATCH_SIZE);
			for (Hold hold : candidates) {
				int updated = holdRepository.expireIfActiveAndExpired(hold.getId(), now);
				if (updated == 1) {
					stockEventRepository.saveAndFlush(
							new StockEvent(hold.getItem(), StockEventType.HOLD_EXPIRED, hold.getQty()));
					expiredCount++;
				}
			}
		} while (candidates.size() == BATCH_SIZE);

		if (expiredCount > 0) {
			LOGGER.info("Expired {} holds", expiredCount);
		}
		return expiredCount;
	}
}
