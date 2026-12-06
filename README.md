# FreshStock — Smart Food Expiration and Inventory Management System

FreshStock adalah aplikasi desktop berbasis Java Swing untuk mengelola persediaan makanan per batch pada toko atau minimarket lokal. Aplikasi ini membantu admin persediaan memantau masa kedaluwarsa, mendahulukan pengeluaran barang yang paling cepat kedaluwarsa (**FEFO**), menghitung diskon dinamis secara otomatis, memberikan rekomendasi restock, serta mengestimasi potensi kerugian stok berisiko.

---

## Overview

- **Latar belakang project:** Produk makanan memiliki umur simpan dan syarat penyimpanan yang beragam. Pencatatan stok tanpa pemisahan batch menyulitkan pengelola mengetahui barang mana yang harus dijual terlebih dahulu, mendeteksi ketidaksesuaian penyimpanan, serta menentukan diskon dan pengadaan ulang secara tepat waktu.
- **Tujuan pengembangan:** Membangun sistem manajemen inventaris berbasis batch dengan arsitektur Object-Oriented Programming (OOP) dan pola MVC berlapis yang menjamin integritas stok dan konsistensi transaksi database.
- **Target pengguna:** Admin persediaan minimarket atau toko makanan lokal (single-store, satu peran Admin).
- **Solusi yang ditawarkan:**
  - Pencatatan persediaan per batch (`InventoryBatch`) lengkap dengan tanggal kedaluwarsa, penyimpanan aktual, kuantitas, dan harga pokok.
  - Alokasi penjualan otomatis menggunakan metode **FEFO** (*First Expired, First Out*) dengan tahap preview sebelum konfirmasi.
  - Diskon dinamis berbasis polimorfisme antara kategori produk **`FRESH`** dan **`PACKAGED`** sesuai sisa hari kedaluwarsa.
  - Deteksi karantina otomatis apabila kondisi penyimpanan aktual tidak sesuai syarat produk, serta pencatatan **Disposal** terpisah dari penjualan.
  - Rekomendasi restock berdasarkan stok layak jual serta estimasi potensi kerugian tanpa penghitungan ganda.

---

## Features

- [x] **Autentikasi & Setup Admin Pertama:** Login admin dengan hash `PBKDF2WithHmacSHA256` (600.000 iterasi) serta form *Setup Admin Pertama* langsung di GUI bila database masih kosong.
- [x] **Dashboard:** Ringkasan jumlah produk aktif, kategori, stok fisik, stok layak jual, produk mendekati kedaluwarsa, potensi kerugian, distribusi status batch, prioritas FEFO, restock, dan riwayat terbaru.
- [x] **Manajemen Data Master (Kategori & Produk):** Tambah, ubah, cari, nonaktifkan, dan hapus data yang belum direferensikan transaksi (termasuk penguncian atribut `SKU`, jenis, dan syarat simpan setelah batch pertama).
- [x] **Manajemen Stok & Transaksi:** Pencatatan stok masuk (`IN`), penjualan multi-batch FEFO dengan preview (`SALE`), dan pembuangan stok kedaluwarsa/karantina (`DISPOSAL`) secara atomik.
- [x] **Smart Inventory:** Pemantauan status batch (`HABIS`, `KEDALUWARSA`, `KARANTINA`, `PRIORITAS`, `MENDEKATI`, `PERHATIAN`, `AMAN`), diskon otomatis, rekomendasi restock, dan rincian potensi kerugian.
- [x] **Laporan & Riwayat Transaksi:** Filter riwayat berdasarkan jenis transaksi, produk, dan rentang tanggal beserta detail snapshot harga pokok, harga jual akhir, dan diskon.
- [ ] **Fitur di luar cakupan v1.0:** Multi-cabang, pemindai barcode, integrasi kasir/pembayaran eksternal, dan notifikasi jarak jauh.

---

## Screenshots

### Login & Setup Admin Pertama
![Login](docs/screenshots/login.png)
![Setup Admin Pertama](docs/screenshots/setup-admin.png)

### Dashboard
![Dashboard](docs/screenshots/dashboard.png)

### Manajemen Produk
![Produk](docs/screenshots/produk.png)

### Stok & Transaksi (Penjualan FEFO)
![Stok dan Transaksi](docs/screenshots/stok-penjualan.png)

### Smart Inventory
![Smart Inventory](docs/screenshots/smart-inventory.png)

### Riwayat Transaksi
![Riwayat Transaksi](docs/screenshots/riwayat.png)

---

## Tech Stack

- **Frontend / GUI:** Java Swing + FlatLaf `3.4.1`
- **Backend / Business Logic:** Java SE (Arsitektur MVC: `model`, `service`, `controller`, `repository`) + JDBC
- **Database:** MySQL 8.x (`freshstock_pbo`, InnoDB, `utf8mb4`) + MySQL Connector/J `8.4.0`
- **Programming Language:** Java (JDK 23+ / target `--release 23`)
- **Tools:** Apache Maven, Apache NetBeans / VS Code, JUnit Jupiter `5.11.4`, Laragon / XAMPP, PlantUML

---

## System Requirements

- **Operating System:** Windows / Linux / macOS
- **Runtime:** Java Development Kit (JDK) 23 atau lebih baru
- **Database:** MySQL Server 8.x (mendukung `CHECK` constraint)
- **Build Tool / IDE:** Apache Maven 3.9+ atau Apache NetBeans (dengan Maven bawaan)

---

## Installation

1. Clone repository:

   ```bash
   git clone https://github.com/ihsanfm626/Smart-Food-Expiraration-and-Inventory-Mangement-System-.git
   ```

2. Masuk ke direktori project:

   ```bash
   cd Smart-Food-Expiraration-and-Inventory-Mangement-System-
   ```

3. Pastikan MySQL Server berjalan, lalu inisialisasi database menggunakan skema pada `database/schema.sql` (dan opsional `database/seed.sql` untuk kategori awal):

   ```sql
   SOURCE database/schema.sql;
   SOURCE database/seed.sql;
   ```

4. Compile project dan verifikasi dependensi Maven:

   ```bash
   mvn test-compile
   ```

---

## Configuration

Koneksi database dan bootstrap akun admin dapat dikonfigurasi melalui environment variable (opsional untuk pengembangan lokal):

| Variabel | Keterangan | Default |
|---|---|---|
| `FRESHSTOCK_DB_URL` | URL JDBC MySQL menuju database `freshstock_pbo` | `jdbc:mysql://localhost:3306/freshstock_pbo` |
| `FRESHSTOCK_DB_USER` | Username koneksi MySQL | `root` |
| `FRESHSTOCK_DB_PASSWORD` | Password koneksi MySQL | *(kosong)* |
| `FRESHSTOCK_ADMIN_PASSWORD` | Password awal otomatis untuk akun `admin` jika tabel `admins` masih kosong | *(opsional — jika kosong, GUI akan menampilkan form Setup Admin Pertama)* |

> Jangan menyimpan kredensial asli di dalam source code, `pom.xml`, atau file konfigurasi yang di-commit ke Git.

---

## How to Run

### Menjalankan Aplikasi Desktop

- **Melalui Apache NetBeans:** Buka folder project Maven ini, pastikan MySQL aktif, lalu klik **Run Project (F6)** (konfigurasi aksi sudah tersedia di `nbactions.xml` dengan main class `id.ac.unsil.freshstock.FreshStock`).
- **Melalui Terminal (Maven):**

  ```bash
  mvn compile org.codehaus.mojo:exec-maven-plugin:3.6.3:exec
  ```

### Menjalankan Pengujian Otomatis

- **Unit & GUI Test (tanpa database MySQL):**

  ```bash
  mvn test -Dfreshstock.integration=false
  ```

- **Validasi Ketat GUI (`-Xlint:all -Werror`):**

  ```bash
  mvn test -Pgui-validation
  ```

- **Seluruh Suite + Integrasi MySQL (pastikan MySQL `freshstock_pbo` aktif):**

  ```bash
  mvn test -Dfreshstock.integration=true
  ```

---

## Project Structure

```text
Smart-Food-Expiraration-and-Inventory-Mangement-System-/
├── database/
│   ├── schema.sql                # DDL 6 tabel database freshstock_pbo
│   └── seed.sql                  # Data kategori awal opsional
├── docs/                         # Dokumentasi OOA, OOD, DATABASE, DESIGN, TESTING, AUDIT_12RA
├── src/
│   ├── main/
│   │   ├── java/id/ac/unsil/freshstock/
│   │   │   ├── FreshStock.java   # Entry point aplikasi Swing
│   │   │   ├── config/           # ConnectionFactory & manajemen transaksi JDBC
│   │   │   ├── controller/       # AuthController, ProductController, InventoryController, AdminSession
│   │   │   ├── exception/        # ValidationException, InsufficientStockException, DataAccessException
│   │   │   ├── model/            # Admin, Category, FoodProduct, FreshFood, PackagedFood, Batch, Transaction
│   │   │   ├── repository/       # Akses data JDBC dengan PreparedStatement & lock FOR UPDATE
│   │   │   ├── service/          # Logika bisnis FEFO, diskon, restock, potensi kerugian, dashboard, riwayat
│   │   │   └── view/             # LoginFrame, MainFrame, dan panel Swing (FlatLaf)
│   │   └── resources/
│   └── test/                     # Pengujian JUnit 5 (unit, controller, GUI, dan integrasi MySQL)
├── nbactions.xml                 # Konfigurasi Run/Debug/Profile NetBeans
├── pom.xml                       # Konfigurasi build & dependensi Maven
└── README.md
```

---

## Usage Guide

1. **Setup Awal / Login:**
   - Saat pertama kali dijalankan pada database kosong (tanpa `FRESHSTOCK_ADMIN_PASSWORD`), aplikasi otomatis membuka layar **Setup Admin Pertama** untuk membuat username dan password admin.
   - Pada sesi berikutnya, masuk menggunakan akun admin yang sudah tersimpan.
2. **Kelola Kategori & Produk:**
   - Buka menu **Kategori** untuk menambah atau mengedit kelompok produk (misalnya *Minuman*, *Makanan Kemasan*, *Roti*).
   - Buka menu **Produk** untuk mendaftarkan produk (`FRESH` atau `PACKAGED`), harga jual rupiah utuh, batas stok minimum & target, serta syarat penyimpanan (`ROOM`, `CHILLER`, `FREEZER`).
3. **Catat Stok Masuk (`IN`):**
   - Buka menu **Stok & Transaksi → Stok masuk**, pilih produk, masukkan kode batch unik, tanggal kedaluwarsa (`dd-MM-yyyy`), penyimpanan aktual, jumlah, dan harga pokok.
   - Jika penyimpanan aktual berbeda dengan syarat produk, sistem memberi peringatan dan mencatat batch berstatus **KARANTINA**.
4. **Catat Penjualan FEFO (`SALE`):**
   - Buka tab **Penjualan**, pilih produk dan jumlah penjualan, lalu klik **Preview FEFO** untuk melihat batch mana saja yang teralokasi, persentase diskon otomatis, dan total bayar.
   - Klik **Konfirmasi penjualan** untuk menyimpan transaksi secara atomik.
5. **Catat Disposal (`DISPOSAL`):**
   - Buka tab **Disposal** untuk membuang stok dari batch berstatus **KEDALUWARSA** atau **KARANTINA** agar saldo fisik berkurang dan nilai pokoknya tercatat dalam riwayat.
6. **Pantau Smart Inventory & Riwayat:**
   - Gunakan menu **Smart Inventory** untuk memantau prioritas penjualan, daftar rekomendasi restock, serta rincian potensi kerugian stok berisiko.
   - Gunakan menu **Riwayat** untuk menelusuri seluruh transaksi berdasarkan jenis, produk, dan periode tanggal, lalu klik ganda baris untuk melihat detail batch dan snapshot harga.

---

## Contributors

| Nama | NPM | Peran |
|---|---|---|
| Muhammad Ihsan Farhan Maulana  | 257006111015 | GUI, Navigasi, Sesi, Controller, & Aset (`controller`, `view`, `resources`) |
| Aulia Syakhira Raina Hakim  1 | 257006111021 | OOP, Validasi, FEFO, Diskon, Restock, & Kerugian (`model`, `exception`, `service`) |
| Muhammad Fathir Maulana | 257006111022 | Skema, Koneksi, Query, Transaksi, & Integrasi DB (`database`, `config`, `repository`) |

---

## License

This project is licensed under the MIT License.

