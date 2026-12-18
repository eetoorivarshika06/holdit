package com.holdit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.Item;

public interface ItemRepository extends JpaRepository<Item, Long> {
}
