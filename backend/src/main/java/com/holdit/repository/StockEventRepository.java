package com.holdit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.StockEvent;
import com.holdit.entity.StockEventType;

public interface StockEventRepository extends JpaRepository<StockEvent, Long> {

	long countByItem_IdAndType(Long itemId, StockEventType type);
}
