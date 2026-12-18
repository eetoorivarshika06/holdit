package com.holdit.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.Order;

public interface OrderRepository extends JpaRepository<Order, Long> {

	Optional<Order> findByHold_IdAndIdempotencyKey(Long holdId, String idempotencyKey);

	Optional<Order> findByIdempotencyKey(String idempotencyKey);

	long countByHold_Id(Long holdId);
}
