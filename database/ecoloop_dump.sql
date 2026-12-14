--
-- PostgreSQL database dump
--

\restrict 7dtqveAcP3pZVEk5yQBg8YpztFkJImS3paxetvUlUDzpqEwcSetsZ7HQrWSFj2B

-- Dumped from database version 16.16
-- Dumped by pg_dump version 16.16

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

ALTER TABLE IF EXISTS ONLY public.shipments DROP CONSTRAINT IF EXISTS shipments_order_id_fkey;
ALTER TABLE IF EXISTS ONLY public.refunds DROP CONSTRAINT IF EXISTS refunds_order_id_fkey;
ALTER TABLE IF EXISTS ONLY public.payments DROP CONSTRAINT IF EXISTS payments_checkout_id_fkey;
ALTER TABLE IF EXISTS ONLY public.orders DROP CONSTRAINT IF EXISTS orders_seller_id_fkey;
ALTER TABLE IF EXISTS ONLY public.orders DROP CONSTRAINT IF EXISTS orders_checkout_id_fkey;
ALTER TABLE IF EXISTS ONLY public.orders DROP CONSTRAINT IF EXISTS orders_buyer_id_fkey;
ALTER TABLE IF EXISTS ONLY public.order_items DROP CONSTRAINT IF EXISTS order_items_order_id_fkey;
ALTER TABLE IF EXISTS ONLY public.order_items DROP CONSTRAINT IF EXISTS order_items_listing_id_fkey;
ALTER TABLE IF EXISTS ONLY public.order_handover_tokens DROP CONSTRAINT IF EXISTS order_handover_tokens_order_id_fkey;
ALTER TABLE IF EXISTS ONLY public.listings DROP CONSTRAINT IF EXISTS listings_supplier_id_fkey;
ALTER TABLE IF EXISTS ONLY public.listings DROP CONSTRAINT IF EXISTS listings_category_id_fkey;
ALTER TABLE IF EXISTS ONLY public.listing_photos DROP CONSTRAINT IF EXISTS listing_photos_listing_id_fkey;
ALTER TABLE IF EXISTS ONLY public.ledger_entries DROP CONSTRAINT IF EXISTS ledger_entries_user_id_fkey;
ALTER TABLE IF EXISTS ONLY public.ledger_entries DROP CONSTRAINT IF EXISTS ledger_entries_order_id_fkey;
ALTER TABLE IF EXISTS ONLY public.checkouts DROP CONSTRAINT IF EXISTS checkouts_buyer_id_fkey;
ALTER TABLE IF EXISTS ONLY public.cart_items DROP CONSTRAINT IF EXISTS cart_items_listing_id_fkey;
ALTER TABLE IF EXISTS ONLY public.cart_items DROP CONSTRAINT IF EXISTS cart_items_buyer_id_fkey;
DROP INDEX IF EXISTS public.shipments_next_stage;
DROP INDEX IF EXISTS public.refunds_order;
DROP INDEX IF EXISTS public.payments_checkout;
DROP INDEX IF EXISTS public.orders_status_delivered;
DROP INDEX IF EXISTS public.orders_status_confirmed;
DROP INDEX IF EXISTS public.orders_seller_created;
DROP INDEX IF EXISTS public.orders_checkout;
DROP INDEX IF EXISTS public.orders_buyer_created;
DROP INDEX IF EXISTS public.order_items_order;
DROP INDEX IF EXISTS public.listings_status_created;
DROP INDEX IF EXISTS public.listings_district_status;
DROP INDEX IF EXISTS public.listings_category_status;
DROP INDEX IF EXISTS public.ledger_user_account;
DROP INDEX IF EXISTS public.ledger_order;
DROP INDEX IF EXISTS public.flyway_schema_history_s_idx;
DROP INDEX IF EXISTS public.checkouts_status_deadline;
ALTER TABLE IF EXISTS ONLY public.users DROP CONSTRAINT IF EXISTS users_pkey;
ALTER TABLE IF EXISTS ONLY public.users DROP CONSTRAINT IF EXISTS users_email_key;
ALTER TABLE IF EXISTS ONLY public.shipments DROP CONSTRAINT IF EXISTS shipments_tracking_no_key;
ALTER TABLE IF EXISTS ONLY public.shipments DROP CONSTRAINT IF EXISTS shipments_pkey;
ALTER TABLE IF EXISTS ONLY public.shipments DROP CONSTRAINT IF EXISTS shipments_order_id_key;
ALTER TABLE IF EXISTS ONLY public.refunds DROP CONSTRAINT IF EXISTS refunds_reference_key;
ALTER TABLE IF EXISTS ONLY public.refunds DROP CONSTRAINT IF EXISTS refunds_pkey;
ALTER TABLE IF EXISTS ONLY public.payments DROP CONSTRAINT IF EXISTS payments_reference_key;
ALTER TABLE IF EXISTS ONLY public.payments DROP CONSTRAINT IF EXISTS payments_pkey;
ALTER TABLE IF EXISTS ONLY public.payments DROP CONSTRAINT IF EXISTS payments_attempt;
ALTER TABLE IF EXISTS ONLY public.orders DROP CONSTRAINT IF EXISTS orders_pkey;
ALTER TABLE IF EXISTS ONLY public.orders DROP CONSTRAINT IF EXISTS orders_one_per_seller;
ALTER TABLE IF EXISTS ONLY public.order_items DROP CONSTRAINT IF EXISTS order_items_unique;
ALTER TABLE IF EXISTS ONLY public.order_items DROP CONSTRAINT IF EXISTS order_items_pkey;
ALTER TABLE IF EXISTS ONLY public.order_handover_tokens DROP CONSTRAINT IF EXISTS order_handover_tokens_pkey;
ALTER TABLE IF EXISTS ONLY public.order_handover_tokens DROP CONSTRAINT IF EXISTS order_handover_tokens_order_id_key;
ALTER TABLE IF EXISTS ONLY public.listings DROP CONSTRAINT IF EXISTS listings_pkey;
ALTER TABLE IF EXISTS ONLY public.listing_photos DROP CONSTRAINT IF EXISTS listing_photos_pkey;
ALTER TABLE IF EXISTS ONLY public.ledger_entries DROP CONSTRAINT IF EXISTS ledger_entries_pkey;
ALTER TABLE IF EXISTS ONLY public.flyway_schema_history DROP CONSTRAINT IF EXISTS flyway_schema_history_pk;
ALTER TABLE IF EXISTS ONLY public.checkouts DROP CONSTRAINT IF EXISTS checkouts_pkey;
ALTER TABLE IF EXISTS ONLY public.checkouts DROP CONSTRAINT IF EXISTS checkouts_idempotency;
ALTER TABLE IF EXISTS ONLY public.categories DROP CONSTRAINT IF EXISTS categories_pkey;
ALTER TABLE IF EXISTS ONLY public.categories DROP CONSTRAINT IF EXISTS categories_name_key;
ALTER TABLE IF EXISTS ONLY public.cart_items DROP CONSTRAINT IF EXISTS cart_items_unique;
ALTER TABLE IF EXISTS ONLY public.cart_items DROP CONSTRAINT IF EXISTS cart_items_pkey;
DROP TABLE IF EXISTS public.users;
DROP TABLE IF EXISTS public.shipments;
DROP TABLE IF EXISTS public.refunds;
DROP TABLE IF EXISTS public.payments;
DROP TABLE IF EXISTS public.orders;
DROP TABLE IF EXISTS public.order_items;
DROP TABLE IF EXISTS public.order_handover_tokens;
DROP TABLE IF EXISTS public.listings;
DROP TABLE IF EXISTS public.listing_photos;
DROP TABLE IF EXISTS public.ledger_entries;
DROP TABLE IF EXISTS public.flyway_schema_history;
DROP TABLE IF EXISTS public.checkouts;
DROP TABLE IF EXISTS public.categories;
DROP TABLE IF EXISTS public.cart_items;
SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: cart_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.cart_items (
    id uuid NOT NULL,
    buyer_id uuid NOT NULL,
    listing_id uuid NOT NULL,
    kg numeric(10,2) NOT NULL,
    created_at bigint NOT NULL,
    updated_at bigint NOT NULL,
    CONSTRAINT cart_items_kg_check CHECK ((kg > (0)::numeric))
);


--
-- Name: categories; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.categories (
    id uuid NOT NULL,
    name character varying(100) NOT NULL,
    unit character varying(10) NOT NULL
);


--
-- Name: checkouts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.checkouts (
    id uuid NOT NULL,
    buyer_id uuid NOT NULL,
    status character varying(20) NOT NULL,
    total bigint NOT NULL,
    ship_address character varying(300),
    idempotency_key character varying(64) NOT NULL,
    payment_deadline bigint NOT NULL,
    paid_at bigint,
    created_at bigint NOT NULL,
    updated_at bigint NOT NULL,
    CONSTRAINT checkouts_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING_PAYMENT'::character varying, 'PAID'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[]))),
    CONSTRAINT checkouts_total_check CHECK ((total >= 0))
);


--
-- Name: flyway_schema_history; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);


--
-- Name: ledger_entries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.ledger_entries (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    account character varying(24) NOT NULL,
    user_id uuid,
    amount bigint NOT NULL,
    created_at bigint NOT NULL,
    CONSTRAINT ledger_entries_account_check CHECK (((account)::text = ANY ((ARRAY['SELLER_HELD'::character varying, 'SELLER_AVAILABLE'::character varying, 'PLATFORM_FEE'::character varying, 'PLATFORM_SHIPPING'::character varying, 'BUYER_REFUND'::character varying])::text[])))
);


--
-- Name: listing_photos; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.listing_photos (
    id uuid NOT NULL,
    listing_id uuid NOT NULL,
    image_url character varying(2048) NOT NULL,
    sort_order integer NOT NULL
);


--
-- Name: listings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.listings (
    id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    category_id uuid NOT NULL,
    title character varying(160) NOT NULL,
    description character varying(5000) NOT NULL,
    total_kg numeric(10,2) NOT NULL,
    available_kg numeric(10,2) NOT NULL,
    district character varying(80) NOT NULL,
    status character varying(20) NOT NULL,
    price_per_kg bigint NOT NULL,
    min_order_kg numeric(10,2) NOT NULL,
    allow_ship boolean DEFAULT true NOT NULL,
    allow_meetup boolean DEFAULT true NOT NULL,
    created_at bigint NOT NULL,
    CONSTRAINT listings_check CHECK (((available_kg >= (0)::numeric) AND (available_kg <= total_kg))),
    CONSTRAINT listings_fulfilment CHECK ((allow_ship OR allow_meetup)),
    CONSTRAINT listings_min_order CHECK (((min_order_kg > (0)::numeric) AND (min_order_kg <= total_kg))),
    CONSTRAINT listings_price_range CHECK (((price_per_kg >= 100) AND (price_per_kg <= 10000000))),
    CONSTRAINT listings_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'COMPLETED'::character varying])::text[]))),
    CONSTRAINT listings_total_kg_check CHECK ((total_kg > (0)::numeric))
);


--
-- Name: order_handover_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.order_handover_tokens (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    token_hash character varying(64) NOT NULL,
    expires_at bigint NOT NULL,
    used_at bigint
);


--
-- Name: order_items; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.order_items (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    listing_id uuid NOT NULL,
    title character varying(160) NOT NULL,
    kg numeric(10,2) NOT NULL,
    price_per_kg bigint NOT NULL,
    subtotal bigint NOT NULL,
    actual_kg numeric(10,2),
    CONSTRAINT order_items_actual CHECK (((actual_kg IS NULL) OR ((actual_kg > (0)::numeric) AND (actual_kg <= kg)))),
    CONSTRAINT order_items_kg_check CHECK ((kg > (0)::numeric)),
    CONSTRAINT order_items_price_per_kg_check CHECK ((price_per_kg > 0)),
    CONSTRAINT order_items_subtotal_check CHECK ((subtotal >= 0))
);


--
-- Name: orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.orders (
    id uuid NOT NULL,
    checkout_id uuid NOT NULL,
    buyer_id uuid NOT NULL,
    seller_id uuid NOT NULL,
    method character varying(10) NOT NULL,
    total_kg numeric(10,2) NOT NULL,
    subtotal bigint NOT NULL,
    service_fee bigint NOT NULL,
    shipping_fee bigint NOT NULL,
    total bigint NOT NULL,
    shipping_route character varying(20),
    ship_address character varying(300),
    buyer_district character varying(80) NOT NULL,
    seller_district character varying(80) NOT NULL,
    status character varying(20) NOT NULL,
    fund_status character varying(20) NOT NULL,
    created_at bigint NOT NULL,
    updated_at bigint NOT NULL,
    confirmed_at bigint,
    cancel_reason character varying(30),
    delivered_at bigint,
    completed_at bigint,
    CONSTRAINT orders_cancel_reason CHECK (((cancel_reason IS NULL) OR ((cancel_reason)::text = ANY ((ARRAY['BUYER_CANCELLED'::character varying, 'SELLER_REJECTED'::character varying, 'SELLER_CANCELLED'::character varying, 'CONFIRM_TIMEOUT'::character varying, 'FULFIL_TIMEOUT'::character varying])::text[])))),
    CONSTRAINT orders_fund_status_check CHECK (((fund_status)::text = ANY ((ARRAY['NONE'::character varying, 'HELD'::character varying, 'RELEASED'::character varying, 'REFUNDED'::character varying, 'PARTIALLY_REFUNDED'::character varying])::text[]))),
    CONSTRAINT orders_method_check CHECK (((method)::text = ANY ((ARRAY['SHIP'::character varying, 'MEETUP'::character varying])::text[]))),
    CONSTRAINT orders_parties CHECK ((buyer_id <> seller_id)),
    CONSTRAINT orders_service_fee_check CHECK ((service_fee >= 0)),
    CONSTRAINT orders_ship_address CHECK ((((method)::text <> 'SHIP'::text) OR (ship_address IS NOT NULL))),
    CONSTRAINT orders_shipping_fee_check CHECK ((shipping_fee >= 0)),
    CONSTRAINT orders_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING_PAYMENT'::character varying, 'PAID'::character varying, 'CONFIRMED'::character varying, 'SHIPPED'::character varying, 'DELIVERED'::character varying, 'COMPLETED'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying])::text[]))),
    CONSTRAINT orders_subtotal_check CHECK ((subtotal >= 0)),
    CONSTRAINT orders_total CHECK ((total = ((subtotal + service_fee) + shipping_fee))),
    CONSTRAINT orders_total_kg_check CHECK ((total_kg > (0)::numeric))
);


--
-- Name: payments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payments (
    id uuid NOT NULL,
    checkout_id uuid NOT NULL,
    attempt_no integer NOT NULL,
    method character varying(10) NOT NULL,
    amount bigint NOT NULL,
    status character varying(10) NOT NULL,
    reference character varying(40) NOT NULL,
    created_at bigint NOT NULL,
    CONSTRAINT payments_amount_check CHECK ((amount >= 0)),
    CONSTRAINT payments_attempt_no_check CHECK ((attempt_no > 0)),
    CONSTRAINT payments_method_check CHECK (((method)::text = ANY ((ARRAY['QRIS'::character varying, 'VA'::character varying, 'EWALLET'::character varying])::text[]))),
    CONSTRAINT payments_status_check CHECK (((status)::text = ANY ((ARRAY['SUCCEEDED'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: refunds; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.refunds (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    amount bigint NOT NULL,
    reason character varying(30) NOT NULL,
    reference character varying(40) NOT NULL,
    created_at bigint NOT NULL,
    CONSTRAINT refunds_amount_check CHECK ((amount > 0))
);


--
-- Name: shipments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.shipments (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    tracking_no character varying(30) NOT NULL,
    stage character varying(20) NOT NULL,
    shipped_at bigint NOT NULL,
    picked_up_at bigint,
    in_transit_at bigint,
    arrived_at bigint,
    next_stage_at bigint,
    CONSTRAINT shipments_stage_check CHECK (((stage)::text = ANY ((ARRAY['WAITING_PICKUP'::character varying, 'PICKED_UP'::character varying, 'IN_TRANSIT'::character varying, 'ARRIVED'::character varying])::text[])))
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id uuid NOT NULL,
    name character varying(120) NOT NULL,
    email character varying(254) NOT NULL,
    password_hash character varying(100) NOT NULL,
    city character varying(80) NOT NULL,
    district character varying(80) NOT NULL,
    created_at bigint NOT NULL
);


--
-- Data for Name: cart_items; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.cart_items (id, buyer_id, listing_id, kg, created_at, updated_at) FROM stdin;
\.


--
-- Data for Name: categories; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.categories (id, name, unit) FROM stdin;
00000000-0000-0000-0000-000000000001	Kain Perca	kg
00000000-0000-0000-0000-000000000002	Kardus Bersih	kg
00000000-0000-0000-0000-000000000003	Botol Plastik	kg
00000000-0000-0000-0000-000000000004	Potongan Kayu	kg
\.


--
-- Data for Name: checkouts; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.checkouts (id, buyer_id, status, total, ship_address, idempotency_key, payment_deadline, paid_at, created_at, updated_at) FROM stdin;
13d4d5b2-6368-4f27-8281-75f57ba11b7b	c6914dc7-4244-4278-bc95-54b8cac3aad1	PAID	34000	\N	efd9f22d-a37e-49e9-a568-9a14674f4e6a	1797282145117	1797280345225	1797280345117	1797280345225
8538ce63-1baf-4b83-ab21-1204e2742eda	31937e5e-9b33-499f-b53b-00e29883dfdb	PAID	38000	Jl. Contoh Konveksi No. 12, Kebayoran Baru, Jakarta Selatan	a50a4973-8608-4160-8526-9f0535dc97da	1797282145494	1797280345524	1797280345494	1797280345524
\.


--
-- Data for Name: flyway_schema_history; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) FROM stdin;
1	1	initial schema	SQL	V1__initial_schema.sql	2004101264	ecoloop	2026-12-15 03:32:16.844731	109	t
2	2	listing pricing	SQL	V2__listing_pricing.sql	1146226807	ecoloop	2026-12-15 03:32:17.007265	47	t
3	3	cart and checkout	SQL	V3__cart_and_checkout.sql	-907297050	ecoloop	2026-12-15 03:32:17.084949	55	t
4	4	payments	SQL	V4__payments.sql	-1172372941	ecoloop	2026-12-15 03:32:17.158431	37	t
5	5	fulfilment	SQL	V5__fulfilment.sql	-839002181	ecoloop	2026-12-15 03:32:17.210578	21	t
6	6	shipping	SQL	V6__shipping.sql	399706133	ecoloop	2026-12-15 03:32:17.249246	24	t
7	7	meetup handover	SQL	V7__meetup_handover.sql	1422521718	ecoloop	2026-12-15 03:32:17.29287	11	t
8	8	drop reservations	SQL	V8__drop_reservations.sql	1629209954	ecoloop	2026-12-15 03:32:17.317783	23	t
\.


--
-- Data for Name: ledger_entries; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.ledger_entries (id, order_id, account, user_id, amount, created_at) FROM stdin;
3b923b9a-7021-4fa8-ae7d-59a723b6e315	c8fbebdb-7660-41ba-adda-d306941f55e7	SELLER_HELD	31937e5e-9b33-499f-b53b-00e29883dfdb	32000	1797280345225
c461f3b2-106d-442f-b900-6298f9e2f83b	c8fbebdb-7660-41ba-adda-d306941f55e7	PLATFORM_FEE	\N	2000	1797280345225
a1ed220e-5920-46a6-8b9c-d120134ac514	c8fbebdb-7660-41ba-adda-d306941f55e7	SELLER_HELD	31937e5e-9b33-499f-b53b-00e29883dfdb	-32000	1797280345445
167b57f7-c231-4541-a1cc-4b6a5ae7aa3a	c8fbebdb-7660-41ba-adda-d306941f55e7	SELLER_AVAILABLE	31937e5e-9b33-499f-b53b-00e29883dfdb	30400	1797280345445
a6180f20-aa8e-43f8-802c-aec69b9c7cca	c8fbebdb-7660-41ba-adda-d306941f55e7	PLATFORM_FEE	\N	-100	1797280345445
b355e616-882d-47f9-9df8-ff1fe38638b6	c8fbebdb-7660-41ba-adda-d306941f55e7	BUYER_REFUND	c6914dc7-4244-4278-bc95-54b8cac3aad1	1700	1797280345445
5c1a023d-ef38-44e8-9d24-ade41ddf698c	471538bc-2e6a-4cec-b15b-f0722ecc64c4	SELLER_HELD	c6914dc7-4244-4278-bc95-54b8cac3aad1	12000	1797280345524
a92f7565-22df-43e4-88a8-08f07ee29ca6	471538bc-2e6a-4cec-b15b-f0722ecc64c4	PLATFORM_FEE	\N	2000	1797280345524
8f558b51-a58a-4a6d-b021-0deb20e61cb8	471538bc-2e6a-4cec-b15b-f0722ecc64c4	PLATFORM_SHIPPING	\N	24000	1797280345524
26f2d12b-4439-4984-9683-580ab35f903c	471538bc-2e6a-4cec-b15b-f0722ecc64c4	SELLER_HELD	c6914dc7-4244-4278-bc95-54b8cac3aad1	-12000	1797280370757
b16b1871-78bf-486c-82ad-7d320dbc9d97	471538bc-2e6a-4cec-b15b-f0722ecc64c4	SELLER_AVAILABLE	c6914dc7-4244-4278-bc95-54b8cac3aad1	12000	1797280370757
\.


--
-- Data for Name: listing_photos; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.listing_photos (id, listing_id, image_url, sort_order) FROM stdin;
\.


--
-- Data for Name: listings; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.listings (id, supplier_id, category_id, title, description, total_kg, available_kg, district, status, price_per_kg, min_order_kg, allow_ship, allow_meetup, created_at) FROM stdin;
a430ce9a-7a70-426b-9473-712cd1f8afea	31937e5e-9b33-499f-b53b-00e29883dfdb	00000000-0000-0000-0000-000000000001	Perca denim biru	Potongan denim ukuran 10-40 cm, tanpa kancing logam.	6.00	6.00	Jakarta Selatan	ACTIVE	8000	1.00	t	t	1797280344925
cf89269b-cf89-4290-b12b-b0045ad2a14d	31937e5e-9b33-499f-b53b-00e29883dfdb	00000000-0000-0000-0000-000000000002	Kardus packing double wall	Kardus bekas kiriman bahan, kokoh, sudah dilipat rapi.	20.00	20.00	Jakarta Selatan	ACTIVE	2000	1.00	t	t	1797280344950
39715906-e94e-4a32-b792-3d2fec40b12e	31937e5e-9b33-499f-b53b-00e29883dfdb	00000000-0000-0000-0000-000000000003	Botol plastik HDPE warna	Botol bekas sabun cair yang sudah dibilas, untuk ecobrick atau kerajinan.	4.20	4.20	Jakarta Pusat	ACTIVE	4000	1.00	t	t	1797280344979
06963692-9e27-42ae-8fd1-2cd59224d0f1	c6914dc7-4244-4278-bc95-54b8cac3aad1	00000000-0000-0000-0000-000000000004	Potongan kayu pinus palet	Sisa bongkar palet, paku sudah dicabut. Panjang 30-80 cm.	15.00	15.00	Jakarta Timur	ACTIVE	3000	1.00	t	t	1797280345027
19ee1b29-355f-4fcb-b8a2-78c22dd25920	31937e5e-9b33-499f-b53b-00e29883dfdb	00000000-0000-0000-0000-000000000001	Kain perca katun warna-warni	Sisa potongan katun dari produksi kemeja, bersih dan kering. Cocok untuk patchwork atau keset.	12.50	8.70	Jakarta Selatan	ACTIVE	8000	1.00	t	t	1797280344862
a6785361-3efa-4829-9ee6-89882f90a562	c6914dc7-4244-4278-bc95-54b8cac3aad1	00000000-0000-0000-0000-000000000003	Botol PET 600 ml bersih	Botol air mineral bekas acara komunitas, sudah dicuci dan tanpa label.	8.75	5.75	Jakarta Timur	ACTIVE	4000	1.00	t	t	1797280345000
\.


--
-- Data for Name: order_handover_tokens; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.order_handover_tokens (id, order_id, token_hash, expires_at, used_at) FROM stdin;
98ee0248-0097-40aa-8505-f008ef8ac96e	c8fbebdb-7660-41ba-adda-d306941f55e7	71aaf6ebd0d60a948ec552aa517155ab9b90d2a8cc44f20674644b9acdd140ef	1797281245363	1797280345436
\.


--
-- Data for Name: order_items; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.order_items (id, order_id, listing_id, title, kg, price_per_kg, subtotal, actual_kg) FROM stdin;
1d7ce52b-a8cd-4688-abbf-000981ec4884	c8fbebdb-7660-41ba-adda-d306941f55e7	19ee1b29-355f-4fcb-b8a2-78c22dd25920	Kain perca katun warna-warni	4.00	8000	32000	3.80
df91e6b4-ebc0-497f-a4f9-994468ceea12	471538bc-2e6a-4cec-b15b-f0722ecc64c4	a6785361-3efa-4829-9ee6-89882f90a562	Botol PET 600 ml bersih	3.00	4000	12000	\N
\.


--
-- Data for Name: orders; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.orders (id, checkout_id, buyer_id, seller_id, method, total_kg, subtotal, service_fee, shipping_fee, total, shipping_route, ship_address, buyer_district, seller_district, status, fund_status, created_at, updated_at, confirmed_at, cancel_reason, delivered_at, completed_at) FROM stdin;
c8fbebdb-7660-41ba-adda-d306941f55e7	13d4d5b2-6368-4f27-8281-75f57ba11b7b	c6914dc7-4244-4278-bc95-54b8cac3aad1	31937e5e-9b33-499f-b53b-00e29883dfdb	MEETUP	4.00	32000	2000	0	34000	\N	\N	Jakarta Timur	Jakarta Selatan	COMPLETED	RELEASED	1797280345117	1797280345445	1797280345322	\N	\N	1797280345445
471538bc-2e6a-4cec-b15b-f0722ecc64c4	8538ce63-1baf-4b83-ab21-1204e2742eda	31937e5e-9b33-499f-b53b-00e29883dfdb	c6914dc7-4244-4278-bc95-54b8cac3aad1	SHIP	3.00	12000	2000	24000	38000	SAME_REGION	Jl. Contoh Konveksi No. 12, Kebayoran Baru, Jakarta Selatan	Jakarta Selatan	Jakarta Timur	COMPLETED	RELEASED	1797280345494	1797280370757	1797280345579	\N	1797280348605	1797280370757
\.


--
-- Data for Name: payments; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.payments (id, checkout_id, attempt_no, method, amount, status, reference, created_at) FROM stdin;
19b70be3-061c-45b5-a47e-3db1f2d601b3	13d4d5b2-6368-4f27-8281-75f57ba11b7b	1	QRIS	34000	SUCCEEDED	SIM-QRIS-EUQ5W2YQ6G	1797280345243
42e5c380-e4d9-440b-9a75-fad37d10b7ab	8538ce63-1baf-4b83-ab21-1204e2742eda	1	QRIS	38000	SUCCEEDED	SIM-QRIS-VNMWU9G9TZ	1797280345536
\.


--
-- Data for Name: refunds; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.refunds (id, order_id, amount, reason, reference, created_at) FROM stdin;
e4f45d1e-5976-4c31-a8e6-7977f4dda180	c8fbebdb-7660-41ba-adda-d306941f55e7	1700	WEIGHT_DIFFERENCE	SIM-RFD-YYM8YYFTM8	1797280345445
\.


--
-- Data for Name: shipments; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.shipments (id, order_id, tracking_no, stage, shipped_at, picked_up_at, in_transit_at, arrived_at, next_stage_at) FROM stdin;
28f1857a-6feb-43f9-bb62-29306a07a9cb	471538bc-2e6a-4cec-b15b-f0722ecc64c4	ECO-SIM-G542TT6K	ARRIVED	1797280345605	1797280346605	1797280347605	1797280348605	\N
\.


--
-- Data for Name: users; Type: TABLE DATA; Schema: public; Owner: -
--

COPY public.users (id, name, email, password_hash, city, district, created_at) FROM stdin;
31937e5e-9b33-499f-b53b-00e29883dfdb	Sari Konveksi	sari@ecoloop.demo	$2a$12$S/LdPZnR75D30iLAgYzfhOWDY/TebFN5RL35WnT6BLr6ViKcycAQ2	DKI Jakarta	Jakarta Selatan	1797280344336
c6914dc7-4244-4278-bc95-54b8cac3aad1	Budi Kriya	budi@ecoloop.demo	$2a$12$HQi9NtRKR8sHLgNZDs9C.Oxzwo4tzONny4wXDlV8uvRQkRS1DoIvu	DKI Jakarta	Jakarta Timur	1797280344658
\.


--
-- Name: cart_items cart_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.cart_items
    ADD CONSTRAINT cart_items_pkey PRIMARY KEY (id);


--
-- Name: cart_items cart_items_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.cart_items
    ADD CONSTRAINT cart_items_unique UNIQUE (buyer_id, listing_id);


--
-- Name: categories categories_name_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.categories
    ADD CONSTRAINT categories_name_key UNIQUE (name);


--
-- Name: categories categories_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.categories
    ADD CONSTRAINT categories_pkey PRIMARY KEY (id);


--
-- Name: checkouts checkouts_idempotency; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.checkouts
    ADD CONSTRAINT checkouts_idempotency UNIQUE (buyer_id, idempotency_key);


--
-- Name: checkouts checkouts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.checkouts
    ADD CONSTRAINT checkouts_pkey PRIMARY KEY (id);


--
-- Name: flyway_schema_history flyway_schema_history_pk; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);


--
-- Name: ledger_entries ledger_entries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ledger_entries
    ADD CONSTRAINT ledger_entries_pkey PRIMARY KEY (id);


--
-- Name: listing_photos listing_photos_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.listing_photos
    ADD CONSTRAINT listing_photos_pkey PRIMARY KEY (id);


--
-- Name: listings listings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.listings
    ADD CONSTRAINT listings_pkey PRIMARY KEY (id);


--
-- Name: order_handover_tokens order_handover_tokens_order_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_handover_tokens
    ADD CONSTRAINT order_handover_tokens_order_id_key UNIQUE (order_id);


--
-- Name: order_handover_tokens order_handover_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_handover_tokens
    ADD CONSTRAINT order_handover_tokens_pkey PRIMARY KEY (id);


--
-- Name: order_items order_items_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_items
    ADD CONSTRAINT order_items_pkey PRIMARY KEY (id);


--
-- Name: order_items order_items_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_items
    ADD CONSTRAINT order_items_unique UNIQUE (order_id, listing_id);


--
-- Name: orders orders_one_per_seller; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_one_per_seller UNIQUE (checkout_id, seller_id);


--
-- Name: orders orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_pkey PRIMARY KEY (id);


--
-- Name: payments payments_attempt; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_attempt UNIQUE (checkout_id, attempt_no);


--
-- Name: payments payments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);


--
-- Name: payments payments_reference_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_reference_key UNIQUE (reference);


--
-- Name: refunds refunds_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refunds
    ADD CONSTRAINT refunds_pkey PRIMARY KEY (id);


--
-- Name: refunds refunds_reference_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refunds
    ADD CONSTRAINT refunds_reference_key UNIQUE (reference);


--
-- Name: shipments shipments_order_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.shipments
    ADD CONSTRAINT shipments_order_id_key UNIQUE (order_id);


--
-- Name: shipments shipments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.shipments
    ADD CONSTRAINT shipments_pkey PRIMARY KEY (id);


--
-- Name: shipments shipments_tracking_no_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.shipments
    ADD CONSTRAINT shipments_tracking_no_key UNIQUE (tracking_no);


--
-- Name: users users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: checkouts_status_deadline; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX checkouts_status_deadline ON public.checkouts USING btree (status, payment_deadline);


--
-- Name: flyway_schema_history_s_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX flyway_schema_history_s_idx ON public.flyway_schema_history USING btree (success);


--
-- Name: ledger_order; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ledger_order ON public.ledger_entries USING btree (order_id);


--
-- Name: ledger_user_account; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ledger_user_account ON public.ledger_entries USING btree (user_id, account);


--
-- Name: listings_category_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX listings_category_status ON public.listings USING btree (category_id, status);


--
-- Name: listings_district_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX listings_district_status ON public.listings USING btree (district, status);


--
-- Name: listings_status_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX listings_status_created ON public.listings USING btree (status, created_at);


--
-- Name: order_items_order; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX order_items_order ON public.order_items USING btree (order_id);


--
-- Name: orders_buyer_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_buyer_created ON public.orders USING btree (buyer_id, created_at);


--
-- Name: orders_checkout; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_checkout ON public.orders USING btree (checkout_id);


--
-- Name: orders_seller_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_seller_created ON public.orders USING btree (seller_id, created_at);


--
-- Name: orders_status_confirmed; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_status_confirmed ON public.orders USING btree (status, confirmed_at);


--
-- Name: orders_status_delivered; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_status_delivered ON public.orders USING btree (status, delivered_at);


--
-- Name: payments_checkout; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX payments_checkout ON public.payments USING btree (checkout_id);


--
-- Name: refunds_order; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX refunds_order ON public.refunds USING btree (order_id);


--
-- Name: shipments_next_stage; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX shipments_next_stage ON public.shipments USING btree (stage, next_stage_at);


--
-- Name: cart_items cart_items_buyer_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.cart_items
    ADD CONSTRAINT cart_items_buyer_id_fkey FOREIGN KEY (buyer_id) REFERENCES public.users(id);


--
-- Name: cart_items cart_items_listing_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.cart_items
    ADD CONSTRAINT cart_items_listing_id_fkey FOREIGN KEY (listing_id) REFERENCES public.listings(id);


--
-- Name: checkouts checkouts_buyer_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.checkouts
    ADD CONSTRAINT checkouts_buyer_id_fkey FOREIGN KEY (buyer_id) REFERENCES public.users(id);


--
-- Name: ledger_entries ledger_entries_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ledger_entries
    ADD CONSTRAINT ledger_entries_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);


--
-- Name: ledger_entries ledger_entries_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ledger_entries
    ADD CONSTRAINT ledger_entries_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: listing_photos listing_photos_listing_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.listing_photos
    ADD CONSTRAINT listing_photos_listing_id_fkey FOREIGN KEY (listing_id) REFERENCES public.listings(id);


--
-- Name: listings listings_category_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.listings
    ADD CONSTRAINT listings_category_id_fkey FOREIGN KEY (category_id) REFERENCES public.categories(id);


--
-- Name: listings listings_supplier_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.listings
    ADD CONSTRAINT listings_supplier_id_fkey FOREIGN KEY (supplier_id) REFERENCES public.users(id);


--
-- Name: order_handover_tokens order_handover_tokens_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_handover_tokens
    ADD CONSTRAINT order_handover_tokens_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);


--
-- Name: order_items order_items_listing_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_items
    ADD CONSTRAINT order_items_listing_id_fkey FOREIGN KEY (listing_id) REFERENCES public.listings(id);


--
-- Name: order_items order_items_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_items
    ADD CONSTRAINT order_items_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);


--
-- Name: orders orders_buyer_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_buyer_id_fkey FOREIGN KEY (buyer_id) REFERENCES public.users(id);


--
-- Name: orders orders_checkout_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_checkout_id_fkey FOREIGN KEY (checkout_id) REFERENCES public.checkouts(id);


--
-- Name: orders orders_seller_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_seller_id_fkey FOREIGN KEY (seller_id) REFERENCES public.users(id);


--
-- Name: payments payments_checkout_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_checkout_id_fkey FOREIGN KEY (checkout_id) REFERENCES public.checkouts(id);


--
-- Name: refunds refunds_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refunds
    ADD CONSTRAINT refunds_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);


--
-- Name: shipments shipments_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.shipments
    ADD CONSTRAINT shipments_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);


--
-- PostgreSQL database dump complete
--

\unrestrict 7dtqveAcP3pZVEk5yQBg8YpztFkJImS3paxetvUlUDzpqEwcSetsZ7HQrWSFj2B

