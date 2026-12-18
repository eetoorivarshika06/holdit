package com.holdit.service.strategy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.ThreadLocalRandom;

import com.holdit.dto.CreateHoldRequest;
import com.holdit.dto.HoldResponse;
import com.holdit.entity.Item;
import com.holdit.service.OptimisticRetryExhaustedException;
import com.holdit.service.ReservationSupport;

@Component
@ConditionalOnProperty(name = "holdit.reservation.strategy", havingValue = "OPTIMISTIC_VERSION")
public class OptimisticVersionReservationStrategy implements ReservationStrategy {

	private static final int MAX_ATTEMPTS = 20;
	private static final long MIN_BACKOFF_MILLIS = 5;
	private static final long MAX_BACKOFF_MILLIS = 26;

	private final ReservationSupport reservationSupport;
	private final TransactionTemplate transactionTemplate;

	@PersistenceContext
	private EntityManager entityManager;

	public OptimisticVersionReservationStrategy(
			ReservationSupport reservationSupport,
			PlatformTransactionManager transactionManager) {
		this.reservationSupport = reservationSupport;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@Override
	public HoldResponse createHold(Long itemId, CreateHoldRequest request) {
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			try {
				return transactionTemplate.execute(transactionStatus -> {
					Item item = reservationSupport.findItem(itemId);
					reservationSupport.assertIdempotencyKeyAvailable(request.idempotencyKey());
					reservationSupport.assertStockAvailable(item, request.qty());
					// Safe: each hold must advance @Version, so concurrent stale attempts roll back and retry.
					entityManager.lock(item, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
					entityManager.flush();
					HoldResponse hold = reservationSupport.persistHoldAndEvent(item, request);
					return hold;
				});
			} catch (RuntimeException exception) {
				if (!isOptimisticLockConflict(exception)) {
					throw exception;
				}
				if (attempt == MAX_ATTEMPTS) {
					throw new OptimisticRetryExhaustedException(MAX_ATTEMPTS);
				}
				pauseBeforeRetry();
			}
		}
		throw new OptimisticRetryExhaustedException(MAX_ATTEMPTS);
	}

	private boolean isOptimisticLockConflict(Throwable throwable) {
		Throwable cause = throwable;
		while (cause != null) {
			if (cause instanceof OptimisticLockException
					|| cause instanceof OptimisticLockingFailureException) {
				return true;
			}
			cause = cause.getCause();
		}
		return false;
	}

	private void pauseBeforeRetry() {
		long delay = ThreadLocalRandom.current().nextLong(MIN_BACKOFF_MILLIS, MAX_BACKOFF_MILLIS);
		try {
			Thread.sleep(delay);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new OptimisticRetryExhaustedException("Reservation was interrupted. Please retry.", exception);
		}
	}
}
