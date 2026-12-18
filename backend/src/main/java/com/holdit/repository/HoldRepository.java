package com.holdit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.holdit.entity.Hold;

public interface HoldRepository extends JpaRepository<Hold, Long> {
}
