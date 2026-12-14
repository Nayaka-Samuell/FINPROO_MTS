# EcoLoop Backend

Ktor REST API (modular monolith) untuk marketplace material sisa EcoLoop. Wilayah (`district`) yang diterima:

* **DKI Jakarta:** `Jakarta Selatan`, `Jakarta Pusat`, `Jakarta Barat`, `Jakarta Timur`, `Jakarta Utara`
* **Bandung Raya:** `Kota Bandung`, `Kota Cimahi`, `Kabupaten Bandung`, `Kabupaten Bandung Barat`

## Jalankan

JDK **17+**. Gradle wrapper sudah disertakan.

```bash
./gradlew run            # Windows: .\gradlew.bat run
./gradlew test           # 54 test (H2 in-memory, migrasi yang sama)
./gradlew installDist    # build/install/ecoloop-backend/bin/
```

Server: `http://localhost:8080/api/v1`. Emulator Android memakai `http://10.0.2.2:8080/api/v1`, perangkat fisik memakai IP LAN komputer. HTTP hanya untuk development; deployment publik harus lewat HTTPS.

## Environment

| Variabel | Default / fungsi |
| --- | --- |
| `PORT` | `8080` |
| `JDBC_DATABASE_URL` / `DB_URL` | URL database. Tanpa keduanya: H2 file `./data/ecoloop` (mode PostgreSQL). Format `postgres://user:pass@host:5432/db` juga diterima |
| `DB_USER`, `DB_PASSWORD` | Kredensial database (mengungguli userinfo di URL) |
| `JWT_SECRET` | Minimal 32 karakter. **Wajib** saat `APP_ENV=production`; di development dibuat acak per proses |
| `JWT_ISSUER`, `JWT_AUDIENCE` | `ecoloop`, `ecoloop-android` |
| `APP_ENV` | `production` mewajibkan `JWT_SECRET` dan allowlist CORS eksplisit |
| `CORS_ORIGINS` / `FRONTEND_URL` | Origin yang diizinkan, dipisah koma |
| `COURIER_STAGE_SECONDS` | Lama tiap tahap kurir simulasi, default `60` |
| `SCHEDULER` | `off` mematikan scheduler (batas waktu & kurir) |

Aplikasi **tidak** membaca file `.env` sendiri; set lewat environment shell atau secret manager platform deploy. Kegagalan koneksi PostgreSQL tidak dialihkan diam-diam ke H2.

Flyway menjalankan migrasi `src/main/resources/db/migration/V1`–`V8` sebelum server menerima trafik. Jangan mengubah migrasi yang sudah diterapkan; tambahkan versi baru. Waktu disimpan sebagai epoch-millisecond dan dikirim sebagai ISO-8601 UTC. Berat `NUMERIC(10,2)` diproses dengan `BigDecimal`; uang dalam Rupiah bulat (`Long`).

## Kontrak API

Payload JSON camelCase. Sukses: `{"data": ...}`. Error: `{"error":{"code":"INSUFFICIENT_STOCK","message":"Stok tidak cukup"}}`.

Status: create 201, lainnya 200. Validasi 400, auth 401, izin 403, tidak ditemukan 404 (pesanan milik orang lain juga 404), konflik stok/status 409, rate limit 429. 🔒 = `Authorization: Bearer <token>`.

| Method | Path `/api/v1` | Payload / catatan |
| --- | --- | --- |
| POST | `/auth/register` | `name, email, password, district, city?` → `{token, user, expiresIn}` |
| POST | `/auth/login` | `email, password` → `{token, user, expiresIn}` |
| GET / PATCH 🔒 | `/me` | PATCH: `name?, city?, district?` |
| GET 🔒 | `/me/balance` | `{held, available, orders[]}`; per pesanan: ditahan, cair, dikembalikan (50 terbaru) |
| GET | `/categories` | 4 kategori, satuan kg |
| GET | `/listings` | `q?, categoryId?, district?, page=1, limit=20` → `{items, page, limit, total}`; hanya ACTIVE |
| GET | `/listings/{id}` | Detail listing |
| POST 🔒 | `/listings` | `categoryId, title, description, totalKg, district, pricePerKg (100–10.000.000), minOrderKg, allowShip, allowMeetup, photos? (≤ 8 URL)` |
| PATCH 🔒 | `/listings/{id}` | Field create opsional; hanya pemilik |
| DELETE 🔒 | `/listings/{id}` | Menonaktifkan (status INACTIVE), riwayat tetap ada |
| GET 🔒 | `/cart` | `{sellers[], itemCount}`, dikelompokkan per penjual |
| PUT / DELETE 🔒 | `/cart/items/{listingId}` | PUT: `kg` |
| POST 🔒 | `/checkouts/quote` | `items[{listingId, kg}], methods{sellerId: SHIP\|MEETUP}, shipAddress?` → harga per pesanan |
| POST 🔒 | `/checkouts` | Sama dengan quote; header **`Idempotency-Key`** (8–64 karakter) wajib. Stok dipotong, batas bayar 30 menit |
| GET 🔒 | `/checkouts/{id}` | Detail checkout + pesanan |
| POST 🔒 | `/checkouts/{id}/pay` | `method: QRIS\|VA\|EWALLET, simulateOutcome: SUCCESS\|FAILED` |
| POST 🔒 | `/checkouts/{id}/cancel` | Batal sebelum bayar, stok kembali |
| GET 🔒 | `/orders?view=buying\|selling` | Daftar pesanan |
| GET 🔒 | `/orders/{id}` | Detail: item, harga, status, dana, pelacakan, berat aktual |
| POST 🔒 | `/orders/{id}/confirm` | Penjual: PAID → CONFIRMED |
| POST 🔒 | `/orders/{id}/reject` | Penjual: PAID → CANCELLED, refund penuh |
| POST 🔒 | `/orders/{id}/cancel` | Pembeli (PAID) atau penjual (PAID/CONFIRMED) → CANCELLED, refund penuh |
| POST 🔒 | `/orders/{id}/ship` | Penjual, metode SHIP: CONFIRMED → SHIPPED, kurir simulasi berjalan |
| POST 🔒 | `/orders/{id}/receive` | Pembeli: DELIVERED → COMPLETED, dana cair |
| POST 🔒 | `/orders/{id}/handover-token` | Pembeli, metode MEETUP, CONFIRMED → `{token, expiresAt}` |
| POST 🔒 | `/orders/{id}/handover` | Penjual: `token, items[{itemId, actualKg}]` → COMPLETED, selisih dikembalikan |
| GET 🔒 | `/impact/me` | `{totalKg, completedOrders, soldKg, boughtKg}` dari pesanan COMPLETED |

### Contoh alur (curl)

```bash
API=http://localhost:8080/api/v1
# 1. Login penjual & pembeli, simpan token
curl -X POST $API/auth/login -H 'Content-Type: application/json' -d '{"email":"sari@ecoloop.demo","password":"password123"}'
# 2. Pembeli checkout satu listing dengan cara ketemu langsung
curl -X POST $API/checkouts -H "Authorization: Bearer $BUYER" -H "Idempotency-Key: $(uuidgen)" \
  -H 'Content-Type: application/json' -d '{"items":[{"listingId":"<id>","kg":2}],"methods":{"<sellerId>":"MEETUP"}}'
# 3. Bayar (simulasi), penjual konfirmasi
curl -X POST $API/checkouts/<checkoutId>/pay -H "Authorization: Bearer $BUYER" -H 'Content-Type: application/json' -d '{"method":"QRIS","simulateOutcome":"SUCCESS"}'
curl -X POST $API/orders/<orderId>/confirm -H "Authorization: Bearer $SELLER"
# 4. Pembeli minta token QR, penjual menyelesaikan dengan berat aktual
curl -X POST $API/orders/<orderId>/handover-token -H "Authorization: Bearer $BUYER"
curl -X POST $API/orders/<orderId>/handover -H "Authorization: Bearer $SELLER" -H 'Content-Type: application/json' \
  -d '{"token":"<token>","items":[{"itemId":"<itemId>","actualKg":1.5}]}'
```

## Aturan bisnis dan keamanan

- **Harga hanya dihitung server.** Subtotal = harga/kg × kg (half-up). Biaya layanan 3%, minimal Rp2.000. Ongkir = tarif dasar + tarif/kg × berat dibulatkan ke atas: satu wilayah 10.000 + 2.000/kg, satu kota 15.000 + 3.000/kg, antarkota 30.000 + 5.000/kg.
- **Konkurensi.** Setiap mutasi mengunci listing (urut id) lalu baris pesanan dalam transaksi READ_COMMITTED. Stok tidak bisa negatif. Transisi status bersyarat (`UPDATE … WHERE status = ?`), jadi aksi yang diulang mendapat 409 tanpa efek ganda.
- **Batas waktu (scheduler tiap 30 detik, idempoten).** Belum dibayar 30 menit → EXPIRED. Belum dikonfirmasi 24 jam atau belum dipenuhi 3 hari → CANCELLED + refund. DELIVERED tanpa konfirmasi pembeli 2 hari → COMPLETED.
- **Dana.** Ledger append-only (`SELLER_HELD`, `SELLER_AVAILABLE`, `PLATFORM_FEE`, `PLATFORM_SHIPPING`, `BUYER_REFUND`). Dana ditahan saat bayar, cair saat COMPLETED, refund lewat gateway simulasi.
- **Serah terima.** Token acak 256 bit, disimpan sebagai SHA-256, dibandingkan constant-time, berlaku 15 menit, sekali pakai; token baru menggantikan yang lama. Berat aktual tidak boleh melebihi yang dibayar. Penjual menerima harga × berat aktual; platform menyimpan porsi biaya layanan yang sama (dibulatkan ke bawah); sisanya dikembalikan ke pembeli, dan stok yang tidak terjual kembali ke listing.
- **Dampak.** `SUM(COALESCE(actual_kg, kg))` dari pesanan COMPLETED, dipisah terjual dan dibeli.
- **Akun.** Password bcrypt cost 12 (hash dummy untuk email tak terdaftar agar waktu respons seragam). JWT HMAC-SHA256 24 jam. Kepemilikan resource dicek di setiap request; pengguna tidak bisa membeli listing sendiri.
- **Rate limit.** 120 request/IP/menit global, 10 request/IP/menit untuk register/login. Di balik reverse proxy, terapkan limit per IP asli di proxy.
- **Log.** Hanya method, path, dan status. Body request, header Authorization, password, dan token tidak pernah dicatat.

## Struktur

```text
src/main/kotlin/com/ecoloop/
  Application.kt   # server, wiring, scheduler
  plugins/         # HTTP, JWT, CORS, rate limit, error, koneksi DB + Flyway
  routes/          # REST routing
  services/        # validasi, otorisasi, aturan bisnis, harga
  repositories/    # akses data Exposed per area (katalog, keranjang, checkout, pembayaran, kirim, serah terima, akun)
  payments/        # payment gateway simulasi
  models/          # definisi tabel
  dtos/            # kontrak JSON
src/main/resources/db/migration/   # V1–V8
src/test/kotlin/com/ecoloop/       # HTTP end-to-end, harga, konkurensi, batas waktu, serah terima
```
