CREATE TABLE items (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    total_stock INTEGER NOT NULL CHECK (total_stock >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE holds (
    id BIGSERIAL PRIMARY KEY,
    item_id BIGINT NOT NULL REFERENCES items(id),
    user_id VARCHAR(100) NOT NULL,
    qty INTEGER NOT NULL CHECK (qty > 0),
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'CONFIRMED', 'EXPIRED')),
    expires_at TIMESTAMPTZ NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_holds_item_id_status ON holds (item_id, status);
CREATE INDEX idx_holds_expires_at ON holds (expires_at);

CREATE TABLE orders (
    id BIGSERIAL PRIMARY KEY,
    hold_id BIGINT NOT NULL UNIQUE REFERENCES holds(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE stock_events (
    id BIGSERIAL PRIMARY KEY,
    item_id BIGINT NOT NULL REFERENCES items(id),
    type VARCHAR(30) NOT NULL CHECK (type IN ('HOLD_CREATED', 'HOLD_CONFIRMED', 'HOLD_EXPIRED')),
    qty INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_stock_events_item_id ON stock_events (item_id);

CREATE FUNCTION prevent_stock_event_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'stock_events rows are append-only';
END;
$$;

CREATE TRIGGER stock_events_append_only
BEFORE UPDATE OR DELETE ON stock_events
FOR EACH ROW
EXECUTE FUNCTION prevent_stock_event_mutation();
