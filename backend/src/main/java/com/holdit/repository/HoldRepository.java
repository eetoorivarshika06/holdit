package com.holdit.repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

import com.holdit.entity.Hold;
import com.holdit.entity.HoldStatus;

public interface HoldRepository extends JpaRepository<Hold, Long> {

	boolean existsByIdempotencyKey(String idempotencyKey);

	@Query("select coalesce(sum(hold.qty), 0) from Hold hold where hold.item.id = :itemId and hold.status = :status")
	long sumQtyByItemIdAndStatus(@Param("itemId") Long itemId, @Param("status") HoldStatus status);
}
