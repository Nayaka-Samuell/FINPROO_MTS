-- Simulated courier for SHIP orders, plus delivery and completion times on orders.
ALTER TABLE orders ADD COLUMN delivered_at BIGINT;
ALTER TABLE orders ADD COLUMN completed_at BIGINT;

CREATE TABLE shipments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    tracking_no VARCHAR(30) NOT NULL UNIQUE,
    stage VARCHAR(20) NOT NULL CHECK (stage IN ('WAITING_PICKUP','PICKED_UP','IN_TRANSIT','ARRIVED')),
    shipped_at BIGINT NOT NULL,
    picked_up_at BIGINT,
    in_transit_at BIGINT,
    arrived_at BIGINT,
    -- When the courier moves to the next stage; NULL once it arrived.
    next_stage_at BIGINT
);
CREATE INDEX shipments_next_stage ON shipments(stage, next_stage_at);
CREATE INDEX orders_status_delivered ON orders(status, delivered_at);
