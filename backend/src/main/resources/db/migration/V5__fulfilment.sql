-- Seller confirmation, cancellations with a reason, and simulated refunds.
ALTER TABLE orders ADD COLUMN confirmed_at BIGINT;
ALTER TABLE orders ADD COLUMN cancel_reason VARCHAR(30);
ALTER TABLE orders ADD CONSTRAINT orders_cancel_reason CHECK (
    cancel_reason IS NULL OR cancel_reason IN ('BUYER_CANCELLED','SELLER_REJECTED','SELLER_CANCELLED','CONFIRM_TIMEOUT','FULFIL_TIMEOUT')
);

CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    amount BIGINT NOT NULL CHECK (amount > 0),
    reason VARCHAR(30) NOT NULL,
    reference VARCHAR(40) NOT NULL UNIQUE,
    created_at BIGINT NOT NULL
);
CREATE INDEX refunds_order ON refunds(order_id);
CREATE INDEX orders_status_confirmed ON orders(status, confirmed_at);
