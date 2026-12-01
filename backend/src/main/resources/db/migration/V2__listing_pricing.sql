-- Marketplace listing fields: price per kg, minimum order, fulfilment options and creation time.
ALTER TABLE listings ADD COLUMN price_per_kg BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE listings ADD COLUMN min_order_kg NUMERIC(10,2) DEFAULT 1 NOT NULL;
ALTER TABLE listings ADD COLUMN allow_ship BOOLEAN DEFAULT TRUE NOT NULL;
ALTER TABLE listings ADD COLUMN allow_meetup BOOLEAN DEFAULT TRUE NOT NULL;
ALTER TABLE listings ADD COLUMN created_at BIGINT DEFAULT 0 NOT NULL;

-- Backfill existing demo listings with sample prices per category (Rupiah per kg).
UPDATE listings SET price_per_kg = CASE category_id
    WHEN '00000000-0000-0000-0000-000000000001' THEN 8000
    WHEN '00000000-0000-0000-0000-000000000002' THEN 2000
    WHEN '00000000-0000-0000-0000-000000000003' THEN 4000
    WHEN '00000000-0000-0000-0000-000000000004' THEN 3000
    ELSE 5000 END;
UPDATE listings SET min_order_kg = LEAST(1.00, total_kg);

ALTER TABLE listings ALTER COLUMN price_per_kg DROP DEFAULT;
ALTER TABLE listings ALTER COLUMN min_order_kg DROP DEFAULT;
ALTER TABLE listings ALTER COLUMN created_at DROP DEFAULT;

ALTER TABLE listings ADD CONSTRAINT listings_price_range CHECK (price_per_kg BETWEEN 100 AND 10000000);
ALTER TABLE listings ADD CONSTRAINT listings_min_order CHECK (min_order_kg > 0 AND min_order_kg <= total_kg);
ALTER TABLE listings ADD CONSTRAINT listings_fulfilment CHECK (allow_ship OR allow_meetup);
CREATE INDEX listings_status_created ON listings(status, created_at);

-- City is now derived from the district (pilot regions: DKI Jakarta and Bandung Raya).
UPDATE users SET city = 'DKI Jakarta' WHERE district LIKE 'Jakarta %';
