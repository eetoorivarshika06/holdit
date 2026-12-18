package com.holdit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.StockEvent;

public interface StockEventRepository extends JpaRepository<StockEvent, Long> {
}
