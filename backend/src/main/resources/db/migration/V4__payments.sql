-- Simulated payments (one row per attempt) and an append-only money ledger.
CREATE TABLE payments (
    id UUID PRIMARY KEY,
    checkout_id UUID NOT NULL REFERENCES checkouts(id),
    attempt_no INT NOT NULL CHECK (attempt_no > 0),
    method VARCHAR(10) NOT NULL CHECK (method IN ('QRIS','VA','EWALLET')),
    amount BIGINT NOT NULL CHECK (amount >= 0),
    status VARCHAR(10) NOT NULL CHECK (status IN ('SUCCEEDED','FAILED')),
    reference VARCHAR(40) NOT NULL UNIQUE,
    created_at BIGINT NOT NULL,
    CONSTRAINT payments_attempt UNIQUE (checkout_id, attempt_no)
);

-- Positive amounts credit the account. Balances are SUM(amount) per account (and user).
CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    account VARCHAR(24) NOT NULL CHECK (account IN ('SELLER_HELD','SELLER_AVAILABLE','PLATFORM_FEE','PLATFORM_SHIPPING','BUYER_REFUND')),
    user_id UUID REFERENCES users(id),
    amount BIGINT NOT NULL,
    created_at BIGINT NOT NULL
);

CREATE INDEX payments_checkout ON payments(checkout_id);
CREATE INDEX ledger_order ON ledger_entries(order_id);
CREATE INDEX ledger_user_account ON ledger_entries(user_id, account);
