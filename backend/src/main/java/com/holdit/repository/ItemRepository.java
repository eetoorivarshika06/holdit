package com.holdit.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import com.holdit.entity.Item;

public interface ItemRepository extends JpaRepository<Item, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select item from Item item where item.id = :itemId")
	Optional<Item> findByIdForUpdate(@Param("itemId") Long itemId);
}
