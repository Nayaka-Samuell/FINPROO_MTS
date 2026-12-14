-- One-time QR handover tokens for MEETUP orders (ADR-006): only the SHA-256 of the token is stored.
CREATE TABLE order_handover_tokens (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    token_hash VARCHAR(64) NOT NULL,
    expires_at BIGINT NOT NULL,
    used_at BIGINT
);
