package com.holdit.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;

public interface HoldRepository extends JpaRepository<Hold, Long> {

	boolean existsByIdempotencyKey(String idempotencyKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select hold from Hold hold where hold.id = :holdId")
	Optional<Hold> findByIdForUpdate(@Param("holdId") Long holdId);

	@Query("select coalesce(sum(hold.qty), 0) from Hold hold where hold.item.id = :itemId and hold.status = :status")
	long sumQtyByItemIdAndStatus(@Param("itemId") Long itemId, @Param("status") HoldStatus status);

	List<Hold> findTop50ByItem_IdOrderByCreatedAtDescIdDesc(Long itemId);

	List<Hold> findTop50ByItem_IdAndStatusOrderByCreatedAtDescIdDesc(Long itemId, HoldStatus status);

	@Query(value = """
			SELECT *
			FROM holds
			WHERE status = 'ACTIVE' AND expires_at <= :now
			ORDER BY expires_at, id
			LIMIT :batchSize
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<Hold> findExpiredActiveForUpdate(@Param("now") Instant now, @Param("batchSize") int batchSize);

	@Modifying(flushAutomatically = true)
	@Query(value = """
			UPDATE holds
			SET status = 'EXPIRED'
			WHERE id = :holdId AND status = 'ACTIVE' AND expires_at <= :now
			""", nativeQuery = true)
	int expireIfActiveAndExpired(@Param("holdId") Long holdId, @Param("now") Instant now);
}
