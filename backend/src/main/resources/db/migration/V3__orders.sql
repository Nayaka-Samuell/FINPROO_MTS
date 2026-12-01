-- Marketplace orders. Money is whole Rupiah; prices are snapshotted at checkout.
CREATE TABLE orders (
    id UUID PRIMARY KEY,
    listing_id UUID NOT NULL REFERENCES listings(id),
    buyer_id UUID NOT NULL REFERENCES users(id),
    seller_id UUID NOT NULL REFERENCES users(id),
    method VARCHAR(10) NOT NULL CHECK (method IN ('SHIP','MEETUP')),
    kg NUMERIC(10,2) NOT NULL CHECK (kg > 0),
    price_per_kg BIGINT NOT NULL CHECK (price_per_kg > 0),
    subtotal BIGINT NOT NULL CHECK (subtotal >= 0),
    service_fee BIGINT NOT NULL CHECK (service_fee >= 0),
    shipping_fee BIGINT NOT NULL CHECK (shipping_fee >= 0),
    total BIGINT NOT NULL,
    shipping_route VARCHAR(20),
    ship_address VARCHAR(300),
    buyer_district VARCHAR(80) NOT NULL,
    seller_district VARCHAR(80) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT','PAID','CONFIRMED','SHIPPED','DELIVERED','COMPLETED','CANCELLED','EXPIRED')),
    idempotency_key VARCHAR(64) NOT NULL,
    payment_deadline BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT orders_total CHECK (total = subtotal + service_fee + shipping_fee),
    CONSTRAINT orders_parties CHECK (buyer_id <> seller_id),
    CONSTRAINT orders_ship_address CHECK (method <> 'SHIP' OR ship_address IS NOT NULL),
    CONSTRAINT orders_idempotency UNIQUE (buyer_id, idempotency_key)
);
CREATE INDEX orders_buyer_created ON orders(buyer_id, created_at);
CREATE INDEX orders_seller_created ON orders(seller_id, created_at);
CREATE INDEX orders_status_deadline ON orders(status, payment_deadline);
