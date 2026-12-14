# EcoLoop ♻️
> **Marketplace material sisa non-B3 untuk UMKM — DKI Jakarta & Bandung Raya**
> *Final Project — Mobile Technology Solution (COSC6103001)*

[![Platform](https://img.shields.io/badge/Platform-Android%20Kotlin-brightgreen?logo=android)](https://developer.android.com/)
[![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%7C%20Material%203-blue?logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Backend](https://img.shields.io/badge/Backend-Ktor%20REST%20API-orange?logo=kotlin)](https://ktor.io/)
[![Database](https://img.shields.io/badge/Database-PostgreSQL-blue?logo=postgresql)](https://www.postgresql.org/)
[![SDG](https://img.shields.io/badge/SDG%2012-Target%2012.5-green?logo=unitednations)](https://sdgs.un.org/goals/goal12)

---

## 📖 1. Ringkasan Produk

**EcoLoop** mempertemukan UMKM yang punya material sisa produksi (konveksi, toko, usaha pengemasan) dengan pembeli yang bisa memakainya lagi (pengrajin, komunitas daur ulang, ecobrick maker). Penjual memasang harga per kg, pembeli membeli lewat keranjang atau *beli sekarang*, lalu barang dikirim kurir atau diserahkan langsung saat bertemu.

* **Wilayah:** DKI Jakarta (Jakarta Selatan, Pusat, Barat, Timur, Utara) dan Bandung Raya (Kota Bandung, Kota Cimahi, Kabupaten Bandung, Kabupaten Bandung Barat).
* **Kategori:** 🧵 Kain Perca · 📦 Kardus Bersih · 🍾 Botol Plastik · 🪵 Potongan Kayu.
* **Satuan:** kilogram, maksimal 2 desimal (`NUMERIC(10,2)`, `BigDecimal`). Uang dalam Rupiah bulat dan selalu dihitung di server.
* **Pembayaran & kurir disimulasikan.** Tidak ada uang sungguhan dan tidak ada integrasi payment gateway atau kurir asli.
* **Dampak:** mendukung **SDG 12 Target 12.5** (mengurangi timbulan limbah lewat penggunaan ulang). Angka dampak hanya dihitung dari pesanan yang benar-benar selesai.

### Fitur aplikasi
| Fitur | Isi |
| :--- | :--- |
| Katalog | Cari, filter kategori & wilayah, detail material, foto ilustrasi berlabel |
| Jual material | Judul, kategori, berat, harga/kg, minimal pembelian, cara transaksi (kirim/ketemu) |
| Keranjang & checkout | Satu checkout bisa berisi beberapa penjual; tiap penjual jadi satu pesanan dengan cara transaksi sendiri |
| Pembayaran (simulasi) | QRIS, Virtual Account, atau e-wallet; batas bayar 30 menit |
| Kirim | Ongkir simulasi menurut jarak wilayah, pelacakan kurir 4 tahap, pembeli menekan *Pesanan diterima* |
| Ketemu langsung | Pembeli menampilkan QR sekali pakai; penjual memindai, menimbang, dan selisih berat dikembalikan ke pembeli |
| Pesanan | Daftar pembelian & penjualan, status lengkap, batal/tolak dengan refund |
| Saldo penjual | Dana ditahan, cair, dan dikembalikan per pesanan |
| Dampak | Total kg tersalurkan, dipisah terjual/dibeli, dengan riwayat pesanan selesai |

---

## 🔄 2. Alur Pesanan

```
[Penjual pasang listing] ──► [Pembeli: keranjang / beli sekarang]
                                        │
                                        ▼
                         [Checkout] ──► PENDING_PAYMENT (stok dipotong, batas bayar 30 menit)
                                        │      └──► tidak dibayar / dibatalkan → EXPIRED / CANCELLED (stok kembali)
                                        ▼
                         [Bayar (simulasi)] ──► PAID (dana DITAHAN platform)
                                        │      └──► penjual tolak / pembeli batal → CANCELLED (refund penuh)
                                        ▼
                         [Penjual konfirmasi ≤ 24 jam] ──► CONFIRMED
                                        │      └──► penjual batal / lewat batas waktu → CANCELLED (refund penuh)
                     ┌──────────────────┴──────────────────┐
                     ▼                                     ▼
              KIRIM (≤ 3 hari)                    KETEMU LANGSUNG (≤ 3 hari)
       SHIPPED → kurir simulasi 4 tahap        Pembeli tampilkan QR (15 menit, sekali pakai)
              → DELIVERED                      Penjual pindai + timbang berat aktual
       Pembeli tekan "Pesanan diterima"        Selisih berat & proporsi biaya layanan
       (otomatis setelah 2 hari)                 dikembalikan ke pembeli
                     │                                     │
                     └──────────────────┬──────────────────┘
                                        ▼
                                   COMPLETED ──► dana CAIR ke penjual, masuk Dampak
```

### Aturan bisnis penting
1. **Harga dari server.** Subtotal = harga/kg × berat (dibulatkan). Biaya layanan 3% (minimal Rp2.000). Ongkir = tarif dasar + tarif per kg (berat dibulatkan ke atas): satu wilayah Rp10.000 + Rp2.000/kg, satu kota Rp15.000 + Rp3.000/kg, antarkota Rp30.000 + Rp5.000/kg.
2. **Tidak ada stok ganda.** Checkout mengunci listing (urut id) lalu baris pesanan dalam satu transaksi; stok tidak bisa negatif. Pesanan yang batal atau kedaluwarsa mengembalikan stok.
3. **Checkout idempoten.** `POST /checkouts` wajib membawa header `Idempotency-Key`, jadi tombol yang tertekan dua kali tidak membuat pesanan ganda.
4. **Transisi status bersyarat.** Setiap perubahan status hanya berlaku dari status yang benar; aksi yang diulang mendapat 409 tanpa efek.
5. **Buku besar append-only.** Dana ditahan, cair, biaya platform, ongkir, dan refund dicatat sebagai entri ledger; saldo penjual dihitung dari ledger.
6. **QR serah terima aman.** Token acak 256 bit, hanya hash SHA-256 yang disimpan, dibandingkan *constant-time*, berlaku 15 menit, sekali pakai.
7. **Dampak sah.** `SUM(berat aktual)` dari pesanan `COMPLETED` saja, bukan berat yang dipesan.

---

## 🏛️ 3. Arsitektur Proyek

```
EcoLoop/
├── backend/                        # Ktor REST API (Kotlin, JVM)
│   ├── src/main/kotlin/com/ecoloop/
│   │   ├── Application.kt          # Server Netty + scheduler (batas waktu & kurir simulasi)
│   │   ├── plugins/                # HTTP, JWT, CORS, rate limit, error, koneksi DB + Flyway
│   │   ├── routes/                 # Routing /api/v1
│   │   ├── services/               # Validasi, otorisasi, aturan bisnis, harga
│   │   ├── repositories/           # Akses data Exposed (katalog, keranjang, checkout, ledger, dst.)
│   │   ├── payments/               # Payment gateway simulasi
│   │   ├── models/                 # Definisi tabel
│   │   └── dtos/                   # Kontrak JSON
│   └── src/main/resources/db/migration/   # Flyway V1–V8
│
├── frontend/                       # Aplikasi Android (Kotlin, Jetpack Compose)
│   └── app/src/main/java/com/ecoloop/app/
│       ├── data/                   # Retrofit API, DTO, SessionStore (JWT di DataStore), repository
│       ├── ui/                     # Tema, komponen, navigasi, QR generator, formatter
│       └── feature/                # Satu folder per fitur (Screen + ViewModel):
│           ├── auth/  home/  detail/  listing/  cart/  checkout/  payment/
│           ├── orders/             # Detail pesanan, kirim, serah terima QR (scan/: CameraX + ML Kit)
│           └── balance/  impact/  profile/
│
├── database/
│   ├── ecoloop_dump.sql            # pg_dump: skema + data contoh
│   └── seed.ps1                    # Pengisi data contoh lewat REST API
├── docker-compose.yml              # PostgreSQL 16 lokal
├── .env.example                    # Contoh variabel database (salin ke .env)
└── README.md
```

---

## 🚀 4. Menjalankan Proyek (Lokal)

### Prasyarat
* **JDK** 17 atau 21.
* **Docker Desktop** (untuk PostgreSQL). Tanpa Docker, backend memakai H2 file lokal.
* **Android Studio** terbaru dengan Android SDK 35.

### A. PostgreSQL (Docker)

```powershell
Copy-Item .env.example .env    # isi DB_PASSWORD dengan password acak milikmu
docker compose up -d --wait    # container ecoloop-postgres, status "healthy"
```

Data disimpan di volume `ecoloop-pgdata`. Port 5432 hanya dibuka untuk `localhost`. Flyway membuat semua tabel otomatis saat backend pertama kali jalan.

### B. Backend

Dari folder root (memuat `.env` ke environment tanpa menampilkan isinya):

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object { $k, $v = $_ -split '=', 2; Set-Item "env:$($k.Trim())" $v.Trim() }
$env:DB_URL = "jdbc:postgresql://localhost:5432/$env:DB_NAME"
cd backend
.\gradlew.bat run
```

Tunggu log `Responding at http://0.0.0.0:8080`. API ada di `http://localhost:8080/api/v1/`.

* Tanpa `JWT_SECRET`, backend membuat secret acak tiap start; setelah restart pengguna diminta login lagi.
* Tanpa `DB_URL`, backend memakai H2 di `backend/data/`.
* `COURIER_STAGE_SECONDS` mengatur kecepatan kurir simulasi (default 60 detik per tahap).

```powershell
.\gradlew.bat test     # 54 test: HTTP end-to-end, aturan bisnis, harga, konkurensi (H2 in-memory)
```

### C. Data contoh

`database/ecoloop_dump.sql` berisi skema + data contoh: **2 akun demo**, **6 listing** di 4 kategori, dan **2 pesanan selesai** (satu dikirim kurir, satu ketemu langsung dengan selisih timbang).

| Akun demo | Wilayah | Password |
| :--- | :--- | :--- |
| `sari@ecoloop.demo` | Jakarta Selatan (penjual kain & kardus) | `password123` |
| `budi@ecoloop.demo` | Jakarta Timur (penjual botol & kayu) | `password123` |

Setiap akun bisa menjual sekaligus membeli.

**Import** (menimpa tabel yang ada):

```powershell
docker cp database/ecoloop_dump.sql ecoloop-postgres:/tmp/ecoloop_dump.sql
docker exec ecoloop-postgres psql -U ecoloop -d ecoloop -v ON_ERROR_STOP=1 -f /tmp/ecoloop_dump.sql
```

**Isi ulang lewat API** (database kosong, backend berjalan):

```powershell
powershell -ExecutionPolicy Bypass -File database\seed.ps1
```

**Export ulang:**

```powershell
docker exec ecoloop-postgres pg_dump -U ecoloop -d ecoloop --no-owner --no-privileges --clean --if-exists -f /tmp/ecoloop_dump.sql
docker cp ecoloop-postgres:/tmp/ecoloop_dump.sql database/ecoloop_dump.sql
```

### D. Aplikasi Android

1. Android Studio → **File > Open** → folder `frontend`, tunggu Gradle Sync.
2. Jalankan backend, lalu **Run ▶** ke emulator.

`BASE_URL` default `http://10.0.2.2:8080/api/v1/` (alamat `localhost` komputer dari emulator).

**HP/tablet fisik** di Wi-Fi yang sama dengan laptop:

```powershell
cd frontend
.\gradlew.bat assembleDebug -PBASE_URL=http://<IP-LAN-laptop>:8080/api/v1/
```

APK ada di `frontend/app/build/outputs/apk/debug/app-debug.apk`. Izinkan port 8080 di Windows Firewall (profil jaringan *Private*). Wi-Fi publik sering memblokir koneksi antarperangkat; gunakan hotspot laptop bila perlu.

**Uji serah terima QR:** buat pesanan dengan cara *Ketemu langsung*, penjual konfirmasi. Pembeli membuka pesanan → **Tampilkan QR**. Penjual di perangkat lain → **Scan QR pembeli** → isi berat → **Selesaikan**. Tanpa kamera (emulator), ketik token yang tampil di bawah QR.

```powershell
.\gradlew.bat testDebugUnitTest   # 33 unit test Android
```

---

## 📡 5. Ringkasan REST API (v1)

Respons sukses berbentuk `{"data": ...}`, error berbentuk `{"error": {"code": "...", "message": "..."}}`. 🔒 = wajib header `Authorization: Bearer <JWT>`.

| Method | Endpoint | Keterangan |
| :--- | :--- | :--- |
| `POST` | `/auth/register`, `/auth/login` | Daftar / masuk, mengembalikan JWT |
| `GET` `PATCH` 🔒 | `/me` | Profil pengguna |
| `GET` 🔒 | `/me/balance` | Saldo penjual: ditahan, cair, rincian per pesanan |
| `GET` | `/categories` | 4 kategori material |
| `GET` | `/listings`, `/listings/{id}` | Katalog aktif (`q`, `categoryId`, `district`, `page`, `limit`) dan detail |
| `POST` `PATCH` `DELETE` 🔒 | `/listings`, `/listings/{id}` | Kelola listing sendiri (DELETE = nonaktif) |
| `GET` 🔒 | `/cart` | Isi keranjang |
| `PUT` `DELETE` 🔒 | `/cart/items/{listingId}` | Atur / hapus berat di keranjang |
| `POST` 🔒 | `/checkouts/quote` | Hitung harga, biaya layanan, ongkir |
| `POST` 🔒 | `/checkouts` | Buat checkout (header `Idempotency-Key`) |
| `GET` 🔒 | `/checkouts/{id}` | Detail checkout |
| `POST` 🔒 | `/checkouts/{id}/pay`, `/checkouts/{id}/cancel` | Bayar (simulasi) / batalkan sebelum bayar |
| `GET` 🔒 | `/orders?view=buying\|selling`, `/orders/{id}` | Daftar & detail pesanan |
| `POST` 🔒 | `/orders/{id}/confirm`, `/reject`, `/cancel` | Konfirmasi / tolak (penjual), batal (pembeli) |
| `POST` 🔒 | `/orders/{id}/ship`, `/receive` | Kirim (penjual), terima (pembeli) |
| `POST` 🔒 | `/orders/{id}/handover-token`, `/handover` | QR pembeli, serah terima + berat aktual (penjual) |
| `GET` 🔒 | `/impact/me` | Total kg tersalurkan, terjual, dibeli |

Detail payload, variabel environment, dan aturan keamanan ada di [`backend/README.md`](backend/README.md).

---

## 🔐 6. Keamanan

* Password di-hash bcrypt (cost 12); JWT HMAC-SHA256 berlaku 24 jam; setiap resource dicek kepemilikannya di server.
* Rate limit: 120 request/IP/menit, 10 request/IP/menit untuk register/login.
* Log tidak mencatat body request, header Authorization, password, atau token.
* `.env`, keystore, database lokal, `local.properties`, dan hasil build tidak dilacak Git.

---

## 👥 7. Tim Pengembang

Proyek ini dikembangkan oleh **Tim 5 — Mobile Technology Solution (MTS LEC)**:
| Nama | NIM | Peran / Kontribusi |
| :--- | :--- | :--- |
| _[nama]_ | _[NIM]_ | _[peran]_ |
| _[nama]_ | _[NIM]_ | _[peran]_ |
| _[nama]_ | _[NIM]_ | _[peran]_ |
| _[nama]_ | _[NIM]_ | _[peran]_ |

---
*EcoLoop — Memberi bahan sisa kesempatan kedua.* 🌍🌱
