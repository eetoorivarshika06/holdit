package com.holdit.entity;

import java.time.Instant;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Immutable
@Table(name = "stock_events")
public class StockEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "item_id", nullable = false)
	private Item item;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private StockEventType type;

	@Column(nullable = false)
	private int qty;

	@Generated(event = EventType.INSERT)
	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	protected StockEvent() {
	}

	public StockEvent(Item item, StockEventType type, int qty) {
		this.item = item;
		this.type = type;
		this.qty = qty;
	}

	public Long getId() {
		return id;
	}

	public Item getItem() {
		return item;
	}

	public StockEventType getType() {
		return type;
	}

	public int getQty() {
		return qty;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
