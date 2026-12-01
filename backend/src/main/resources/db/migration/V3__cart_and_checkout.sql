-- Cart -> checkout (one payment) -> orders (one per seller) -> order items. Money is whole Rupiah.
CREATE TABLE cart_items (
    id UUID PRIMARY KEY,
    buyer_id UUID NOT NULL REFERENCES users(id),
    listing_id UUID NOT NULL REFERENCES listings(id),
    kg NUMERIC(10,2) NOT NULL CHECK (kg > 0),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT cart_items_unique UNIQUE (buyer_id, listing_id)
);

CREATE TABLE checkouts (
    id UUID PRIMARY KEY,
    buyer_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT','PAID','EXPIRED','CANCELLED')),
    total BIGINT NOT NULL CHECK (total >= 0),
    ship_address VARCHAR(300),
    idempotency_key VARCHAR(64) NOT NULL,
    payment_deadline BIGINT NOT NULL,
    paid_at BIGINT,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT checkouts_idempotency UNIQUE (buyer_id, idempotency_key)
);

CREATE TABLE orders (
    id UUID PRIMARY KEY,
    checkout_id UUID NOT NULL REFERENCES checkouts(id),
    buyer_id UUID NOT NULL REFERENCES users(id),
    seller_id UUID NOT NULL REFERENCES users(id),
    method VARCHAR(10) NOT NULL CHECK (method IN ('SHIP','MEETUP')),
    total_kg NUMERIC(10,2) NOT NULL CHECK (total_kg > 0),
    subtotal BIGINT NOT NULL CHECK (subtotal >= 0),
    service_fee BIGINT NOT NULL CHECK (service_fee >= 0),
    shipping_fee BIGINT NOT NULL CHECK (shipping_fee >= 0),
    total BIGINT NOT NULL,
    shipping_route VARCHAR(20),
    ship_address VARCHAR(300),
    buyer_district VARCHAR(80) NOT NULL,
    seller_district VARCHAR(80) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT','PAID','CONFIRMED','SHIPPED','DELIVERED','COMPLETED','CANCELLED','EXPIRED')),
    fund_status VARCHAR(20) NOT NULL CHECK (fund_status IN ('NONE','HELD','RELEASED','REFUNDED','PARTIALLY_REFUNDED')),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT orders_total CHECK (total = subtotal + service_fee + shipping_fee),
    CONSTRAINT orders_parties CHECK (buyer_id <> seller_id),
    CONSTRAINT orders_ship_address CHECK (method <> 'SHIP' OR ship_address IS NOT NULL),
    CONSTRAINT orders_one_per_seller UNIQUE (checkout_id, seller_id)
);

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    listing_id UUID NOT NULL REFERENCES listings(id),
    title VARCHAR(160) NOT NULL,
    kg NUMERIC(10,2) NOT NULL CHECK (kg > 0),
    price_per_kg BIGINT NOT NULL CHECK (price_per_kg > 0),
    subtotal BIGINT NOT NULL CHECK (subtotal >= 0),
    actual_kg NUMERIC(10,2),
    CONSTRAINT order_items_actual CHECK (actual_kg IS NULL OR (actual_kg > 0 AND actual_kg <= kg)),
    CONSTRAINT order_items_unique UNIQUE (order_id, listing_id)
);

CREATE INDEX checkouts_status_deadline ON checkouts(status, payment_deadline);
CREATE INDEX orders_buyer_created ON orders(buyer_id, created_at);
CREATE INDEX orders_seller_created ON orders(seller_id, created_at);
CREATE INDEX orders_checkout ON orders(checkout_id);
CREATE INDEX order_items_order ON order_items(order_id);
