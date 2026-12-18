package com.holdit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.Order;

public interface OrderRepository extends JpaRepository<Order, Long> {
}
