# Ekosistem Perbankan & Analitik Finansial (Enterprise & Big Data)

Sistem perbankan inti (*Core Banking*), pembukuan ganda (*Immutable Double-Entry Ledger*), pemrosesan data berskala besar, deteksi penipuan berbasis statistik (*Statistical Fraud Detection*), serta portal audit eksekutif dalam satu arsitektur monorepo terintegrasi.

Proyek ini dirancang untuk mensimulasikan standar infrastruktur finansial tingkat *enterprise* dengan menggabungkan **8 teknologi utama**: **Java 21**, **Scala 2.13**, **Python 3**, **Pandas**, **TypeScript**, **Oracle Database 23ai**, **PostgreSQL 16**, dan **Bash**.

---

## Arsitektur Sistem

Ekosistem ini memisahkan beban kerja transaksional (*OLTP*) dan analitik (*OLAP*) agar pemrosesan deteksi anomali berskala besar tidak membebani performa transaksi nasabah secara *real-time*:

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                     Admin & Audit Portal (TypeScript / Next.js)              │
│                               Port :3000                                     │
└───────────────┬──────────────────────────────────────────────┬───────────────┘
                │ REST API (Idempotency Key)                   │ REST API
                ▼                                              ▼
┌───────────────────────────────┐              ┌───────────────────────────────┐
│   Core Banking & Ledger       │              │  Fraud & Analytics Engine     │
│   Java 21 + Spring Boot 3.3   │              │  Python 3 + Pandas + FastAPI  │
│          Port :8080           │              │          Port :8000           │
└───────────────┬───────────────┘              └───────┬───────────────▲───────┘
                │ JDBC (ACID / Pessimistic Lock)       │ Read/Write    │ Upsert
                ▼                                      ▼               │
┌───────────────────────────────┐              ┌───────────────────────────────┐
│     Oracle Database 23ai      │              │        PostgreSQL 16          │
│     (OLTP Source of Truth)    │              │     (OLAP & Fraud Alerts)     │
│          Port :1521           │              │          Port :5432           │
└───────────────┬───────────────┘              └───────────────▲───────────────┘
                │ Parallel JDBC Extract                        │ Staging Write
                └──────► Apache Spark ETL (Scala 2.13) ────────┘
                                                               │
                 [ Bash Ops Scripts: Backup, Log Rotation, Batch Orchestrator ]
```

---

## Ringkasan Komponen & Tech Stack

| Komponen | Direktori | Teknologi Utama | Port / Mode | Tanggung Jawab |
| :--- | :--- | :--- | :--- | :--- |
| **Core Banking & Ledger** | `/` (root) | Java 21, Spring Boot 3.3.5, Spring Data JPA, Flyway, OpenAPI | `8080` | Transaksi ACID, pembukuan *double-entry* *immutable*, kontrol konkurensi, manajemen rekening. |
| **Big Data ETL Pipeline** | `analytics-spark/` | Scala 2.13, Apache Spark 3.5.3, `ojdbc11`, PostgreSQL JDBC | Batch | Ekstraksi paralel dari Oracle dan agregasi *1-hour rolling window* ke PostgreSQL. |
| **Fraud & Analytics API** | `fraud-detector-py/` | Python 3.11+, Pandas, NumPy, FastAPI, SQLAlchemy, Pytest | `8000` | Pembersihan data, normalisasi kurs, deteksi anomali statistik, & API analitik. |
| **Admin & Audit Portal** | `admin-portal/` | TypeScript (Strict), Next.js 14 (App Router), Tailwind CSS, Recharts | `3000` | Dasbor eksekutif arus kas, pusat investigasi *fraud*, & inspektor buku besar. |
| **Ops & DevOps Scripts** | `ops-scripts/` | Bash (`set -euo pipefail`), `expdp`, `pg_dump`, `crontab` | CLI / Cron | Backup database otomatis, rotasi log *copytruncate*, & orkestrasi *batch pipeline*. |

---

## Fitur Utama & Standar Rekayasa

### 1. Core Banking & Immutable Ledger (`Java 21` + `Oracle 23ai`)
* **Double-Entry Bookkeeping:** Setiap mutasi dana wajib mencatat entri `DEBIT` dan `CREDIT` yang seimbang ($\sum \text{DEBIT} = \sum \text{CREDIT}$) pada tabel `ledger_entries`, didukung akun internal bank (`SYSTEM_VAULT_IDR` dan `SYSTEM_VAULT_USD`).
* **Immutability & Reversal:** Tabel `transactions` dan `ledger_entries` bersifat *append-only*. Pembatalan transaksi dilakukan melalui mekanisme *Reversal* (membuat jurnal pembalik baru).
* **Concurrency & Anti-Deadlock:** Menggunakan `@Transactional(isolation = Isolation.READ_COMMITTED)` dan *Pessimistic Write Lock* (`SELECT ... FOR UPDATE`). Penguncian dua rekening pada transfer diurutkan berdasarkan UUID rekening secara leksikografis untuk mencegah *deadlock*.
* **Idempotency & RFC 7807:** Mendukung header `X-Idempotency-Key` pada seluruh endpoint mutasi serta penanganan error standar `ProblemDetail` (RFC 7807).
* **Presisi Finansial:** Kalkulasi menggunakan `BigDecimal` (`RoundingMode.HALF_EVEN`) yang dipetakan ke `NUMBER(19, 4)` di Oracle.

### 2. Big Data ETL & Statistical Fraud Engine (`Scala Spark` + `Python Pandas` + `PostgreSQL 16`)
* **Spark Parallel Ingestion:** Mengekstrak data `ACCOUNTS`, `TRANSACTIONS`, dan `LEDGER_ENTRIES` dari Oracle dan menghitung metrik jendela waktu 1 jam (`tx_count_1h`, `tx_volume_1h`).
* **Data Cleaning & FX Normalization:** Deduplikasi transaksi, penanganan *missing values*, dan konversi multi-mata uang (`IDR`, `USD`, `EUR`, `SGD`) ke basis IDR menggunakan Pandas.
* **Multi-Layer Anomaly Detection:**
  * **Modified Z-Score:** Mendeteksi lonjakan nominal ekstrem dibandingkan median historis rekening.
  * **IQR Outlier Fence:** Menandai transaksi yang melampaui batas atas kuartil (*Interquartile Range*).
  * **1-Hour Velocity Check:** Mendeteksi *burst* transaksi frekuensi tinggi dalam jendela 1 jam (`>= 5` transaksi).
  * **Extreme Transaction Threshold:** Deteksi langsung transaksi tunggal bernilai ekstrem (`>= 1 Miliar IDR`).

### 3. Admin & Audit Portal (`TypeScript` + `Next.js 14`)
* **Executive Cashflow & Risk Dashboard (`/`):** KPI volume transaksi, rata-rata skor risiko, grafik batang `CREDIT` vs `DEBIT` harian, serta pemicu *on-demand* untuk menjalankan pipeline analitik.
* **Fraud Investigation Center (`/fraud-alerts`):** Pemindaian otomatis peringatan penipuan, filter berdasarkan status (`OPEN`, `INVESTIGATING`, `RESOLVED`, `FALSE_POSITIVE`) dan *risk score*, serta aksi langsung **Freeze Account** yang terintegrasi ke Core Banking API (`:8080`).
* **Ledger & Account Inspector (`/accounts`):** Pembukaan rekening nasabah baru, simulasi Setor (`Deposit`) dan Transfer idempoten, daftar rekening nasabah, serta inspeksi riwayat mutasi buku besar *double-entry*.

### 4. Otomasi Operasional (`Bash`)
* `ops-scripts/backup_databases.sh`: Dump database Oracle (`expdp`) dan PostgreSQL (`pg_dump -Fc`) terkompresi `gzip` dengan kebijakan retensi 7 hari.
* `ops-scripts/rotate_logs.sh`: Rotasi log non-destruktif (*copytruncate*) saat ukuran file melebihi batas (default 10 MB) dengan retensi arsip 14 hari.
* `ops-scripts/run_batch_pipeline.sh`: Orkestrasi *end-to-end* yang memverifikasi kesehatan FastAPI, menjalankan job Scala Spark, dan memicu analisis Pandas.

---

## Struktur Direktori Monorepo

```text
.
├── docker-compose.yml                  # Oracle 23ai Free & PostgreSQL 16 containers
├── pom.xml                             # Konfigurasi Maven Java 21 & Spring Boot 3.3.5
├── src/
│   ├── main/java/com/corebank/ledger/
│   │   ├── account/                    # Domain rekening, status, & pessimistic lock
│   │   ├── transaction/                # Orkestrasi transfer, deposit, withdraw, reversal
│   │   ├── entry/                      # Buku besar double-entry & mutasi rekening
│   │   ├── audit/                      # Pencatatan jejak audit keamanan
│   │   └── common/                     # GlobalExceptionHandler (RFC 7807), CORS, OpenAPI
│   ├── main/resources/db/migration/    # Skrip migrasi Flyway Oracle (V1 & V2)
│   └── test/java/com/corebank/ledger/  # Concurrency Integration Test (50 threads)
├── analytics-spark/
│   ├── build.sbt                       # Konfigurasi Scala 2.13 & Apache Spark 3.5.3
│   ├── init-analytics-db.sql           # Skema DDL PostgreSQL 16
│   └── src/main/scala/.../             # TransactionAggregationJob.scala
├── fraud-detector-py/
│   ├── requirements.txt                # Pandas, NumPy, FastAPI, SQLAlchemy, Pytest
│   ├── app/                            # Anomaly engine, schemas, & FastAPI endpoints
│   └── tests/                          # Unit test deteksi anomali Pandas
├── admin-portal/
│   ├── package.json                    # Next.js 14, TypeScript, Tailwind, Recharts
│   └── src/                            # App Router pages, komponen UI, & API client
└── ops-scripts/
    ├── backup_databases.sh             # Otomasi backup Oracle & PostgreSQL
    ├── rotate_logs.sh                  # Otomasi rotasi log service
    └── run_batch_pipeline.sh           # Orkestrasi Spark + Pandas pipeline
```

---

## Panduan Menjalankan Proyek

### Prasyarat
* **Docker & Docker Compose**
* **Java 21**, **Maven (`mvn`)**, dan **sbt**
* **Python 3.11+**
* **Node.js 18+ & npm**

### 1. Jalankan Database (Oracle 23ai Free & PostgreSQL 16)
```bash
docker compose up -d
docker compose ps
```
Tunggu hingga status container `oracle-db` dan `analytics-db` menjadi `healthy`.

### 2. Jalankan Core Banking Backend (`:8080`)
```bash
mvn spring-boot:run
```
* **Swagger UI:** `http://localhost:8080/swagger-ui.html`
* **Actuator Health:** `http://localhost:8080/actuator/health`

### 3. Jalankan Fraud Detector & Analytics API (`:8000`)
```bash
cd fraud-detector-py
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```
* **FastAPI Docs:** `http://localhost:8000/docs`

### 4. Jalankan Admin & Audit Portal (`:3000`)
```bash
cd admin-portal
cp .env.local.example .env.local
npm install
npm run dev
```
* **Web Portal:** `http://localhost:3000`

### 5. Jalankan Batch Analytics Pipeline (Spark + Pandas)
Dari direktori root proyek, jalankan skrip orkestrator untuk mengekstrak data transaksi dari Oracle dan memproses deteksi anomali ke PostgreSQL:
```bash
./ops-scripts/run_batch_pipeline.sh
```

---

## Pengujian (Testing)

* **Core Banking Concurrency & ACID Integration Test (50 Concurrent Threads + Oracle Testcontainers):**
  ```bash
  mvn test
  ```
* **Pandas Statistical Fraud Engine Unit Tests:**
  ```bash
  cd fraud-detector-py
  source .venv/bin/activate
  pytest -v
  ```

---

## Daftar Endpoint Utama

### Core Banking Service (`http://localhost:8080`)
| Method | Endpoint | Deskripsi |
| :--- | :--- | :--- |
| `POST` | `/api/v1/accounts` | Membuka rekening nasabah baru |
| `GET` | `/api/v1/accounts` | Mengambil daftar rekening (filter opsional `?category=CUSTOMER`) |
| `GET` | `/api/v1/accounts/{accountNumber}` | Melihat detail dan saldo rekening |
| `PATCH` | `/api/v1/accounts/{accountNumber}/status` | Mengubah status rekening (`ACTIVE`, `FROZEN`, `CLOSED`) |
| `GET` | `/api/v1/accounts/{accountNumber}/statement` | Mengambil riwayat mutasi buku besar terpaginasi |
| `POST` | `/api/v1/transactions/deposit` | Setor dana (wajib header `X-Idempotency-Key`) |
| `POST` | `/api/v1/transactions/withdraw` | Tarik dana (wajib header `X-Idempotency-Key`) |
| `POST` | `/api/v1/transactions/transfer` | Transfer antar-rekening (wajib header `X-Idempotency-Key`) |
| `POST` | `/api/v1/transactions/{transactionId}/reverse` | Membuat jurnal pembalik (*reversal*) transaksi |
| `GET` | `/api/v1/transactions/metrics` | Ekspor metrik transaksi selesai untuk pipeline analitik |

### Fraud & Analytics Service (`http://localhost:8000`)
| Method | Endpoint | Deskripsi |
| :--- | :--- | :--- |
| `GET` | `/health` | Pemeriksaan status kesehatan layanan analitik |
| `POST` | `/api/analytics/run-pipeline` | Sinkronisasi data dan menjalankan deteksi anomali Pandas |
| `GET` | `/api/analytics/cashflow` | Mengambil agregasi arus kas harian (`CREDIT` vs `DEBIT`) |
| `GET` | `/api/analytics/fraud-alerts` | Mengambil daftar peringatan penipuan (filter `status` & `min_risk_score`) |
| `PATCH` | `/api/analytics/fraud-alerts/{alertId}` | Memperbarui status investigasi peringatan penipuan |