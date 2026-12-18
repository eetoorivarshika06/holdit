package com.holdit.entity;

import java.time.Instant;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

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
@Table(name = "holds")
public class Hold {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "item_id", nullable = false)
	private Item item;

	@Column(name = "user_id", nullable = false, length = 100)
	private String userId;

	@Column(nullable = false)
	private int qty;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private HoldStatus status;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
	private String idempotencyKey;

	@Generated(event = EventType.INSERT)
	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	protected Hold() {
	}

	public Hold(Item item, String userId, int qty, HoldStatus status, Instant expiresAt, String idempotencyKey) {
		this.item = item;
		this.userId = userId;
		this.qty = qty;
		this.status = status;
		this.expiresAt = expiresAt;
		this.idempotencyKey = idempotencyKey;
	}

	public Long getId() {
		return id;
	}

	public Item getItem() {
		return item;
	}

	public String getUserId() {
		return userId;
	}

	public int getQty() {
		return qty;
	}

	public HoldStatus getStatus() {
		return status;
	}

	public void setStatus(HoldStatus status) {
		this.status = status;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
