# DATABASE — Rancangan MySQL

## Prinsip
Database `freshstock_pbo`, MySQL dengan InnoDB, utf8mb4. Laragon digunakan untuk menjalankan MySQL lokal. Gunakan satu skema berikut di seluruh laptop. Gunakan database baru ini agar database FreshStock lama tidak tersentuh. DDL di bawah adalah rancangan yang harus dijalankan dan diuji saat inisialisasi; belum dieksekusi pada server MySQL. Tidak berisi data rahasia.

## Relasi
- categories 1:N products
- products 1:N inventory_batches dan 1:N stock_transactions
- admins 1:N stock_transactions
- stock_transactions 1:N transaction_details
- inventory_batches 1:N transaction_details

## SQL awal (salin ke database/schema.sql ketika membuat proyek)
```sql
CREATE DATABASE IF NOT EXISTS freshstock_pbo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE freshstock_pbo;

CREATE TABLE admins (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(50) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE categories (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL UNIQUE
) ENGINE=InnoDB;

CREATE TABLE products (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  sku VARCHAR(50) NOT NULL UNIQUE,
  name VARCHAR(150) NOT NULL,
  category_id BIGINT NOT NULL,
  type ENUM('FRESH','PACKAGED') NOT NULL,
  selling_price DECIMAL(15,0) NOT NULL,
  min_stock INT NOT NULL,
  target_stock INT NOT NULL,
  required_storage ENUM('ROOM','CHILLER','FREEZER') NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE RESTRICT,
  CHECK (selling_price > 0),
  CHECK (min_stock >= 0 AND target_stock > min_stock)
) ENGINE=InnoDB;

CREATE TABLE inventory_batches (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id BIGINT NOT NULL,
  batch_code VARCHAR(50) NOT NULL,
  expiry_date DATE NOT NULL,
  actual_storage ENUM('ROOM','CHILLER','FREEZER') NOT NULL,
  quantity INT NOT NULL,
  unit_cost DECIMAL(15,0) NOT NULL,
  UNIQUE (product_id, batch_code),
  INDEX idx_fefo (product_id, expiry_date, id),
  FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE RESTRICT,
  CHECK (quantity >= 0),
  CHECK (unit_cost > 0)
) ENGINE=InnoDB;

CREATE TABLE stock_transactions (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id BIGINT NOT NULL,
  admin_id BIGINT NOT NULL,
  type ENUM('IN','SALE','DISPOSAL') NOT NULL,
  created_at DATETIME NOT NULL,
  FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE RESTRICT,
  FOREIGN KEY (admin_id) REFERENCES admins(id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE transaction_details (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  transaction_id BIGINT NOT NULL,
  batch_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  unit_cost DECIMAL(15,0) NOT NULL,
  unit_sale_price DECIMAL(15,0) NOT NULL DEFAULT 0,
  discount_percent INT NOT NULL DEFAULT 0,
  FOREIGN KEY (transaction_id) REFERENCES stock_transactions(id) ON DELETE RESTRICT,
  FOREIGN KEY (batch_id) REFERENCES inventory_batches(id) ON DELETE RESTRICT,
  CHECK (quantity > 0),
  CHECK (unit_cost > 0 AND unit_sale_price >= 0),
  CHECK (discount_percent BETWEEN 0 AND 100)
) ENGINE=InnoDB;
```

## Data dan validasi
- `products` tidak memiliki kolom stok. Stok fisik = SUM(quantity) dari batch; stok layak jual dihitung service. Jangan menyimpan status kedaluwarsa, diskon, dan rekomendasi restock sebagai kolom tetap karena berubah terhadap tanggal.
- Tanggal transaksi dibuat aplikasi (Asia/Jakarta), bukan mencampur timezone server dan laptop. MySQL DATE menyimpan tanggal kedaluwarsa tanpa jam.
- Harga pokok batch dan harga jual/discount transaksi merupakan snapshot. Perubahan harga master tidak mengubah riwayat. `unit_sale_price` pada detail SALE adalah harga akhir setelah diskon.
- Detail harus menunjuk batch dari produk yang sama dengan header. Validasi service karena FK sederhana tidak memaksakan kesamaan produk.
- Semua transaksi stok mengunci produk terlebih dahulu, lalu batch terkait (urut ID bila beberapa), menggunakan koneksi yang sama, autocommit=false. Disposal mencari product_id batch, mengunci produk, lalu baca ulang batch dengan lock dan validasi. Update kuantitas, insert header dan detail, commit; rollback pada exception. Tidak boleh commit di repository stok.
- Semua query input menggunakan PreparedStatement. Jalankan validasi BR01–BR12 di Java juga, jangan hanya mengandalkan CHECK SQL. Gunakan MySQL 8.x yang mendukung CHECK; konfirmasi instalasi lokal sebelum menjalankan DDL.
- Hapus data master hanya jika belum dipakai. Jika sudah ada batch, SKU, tipe dan syarat simpan tidak boleh berubah; status nonaktif hanya jika saldo semua batch nol. Riwayat tidak dapat diubah/dihapus dari UI.
- Akun pertama: buat username `admin` pada DB kosong lewat kode bootstrap yang membaca `FRESHSTOCK_ADMIN_PASSWORD`; simpan hash PBKDF2-HMAC-SHA256 dengan salt acak (format yang memuat iterasi, salt, hash). Gunakan 600.000 iterasi sebagai pilihan implementasi awal; verifikasi menggunakan perbandingan konstan. Jika akun sudah ada, jangan reset otomatis. Tidak ada password default yang di-commit.

## Data demonstrasi yang disarankan
Gunakan tanggal relatif terhadap tanggal demo `T`, bukan tanggal tetap. Buat via GUI setelah akun admin ada.
| SKU | Produk | Tipe | Penyimpanan wajib | Harga jual | Minimum | Target |
|---|---|---|---|---:|---:|---:|
| FS001 | Susu segar | FRESH | CHILLER | 20000 | 5 | 20 |
| FS002 | Biskuit | PACKAGED | ROOM | 10000 | 4 | 15 |
| FS003 | Roti | FRESH | ROOM | 12000 | 5 | 20 |

Untuk FS001, batch A qty 4 expiry T+2, batch B qty 6 expiry T+10, keduanya CHILLER, harga pokok 12000. Batch C qty 3 expiry T+3 actual ROOM, harga pokok 12000, status karantina. Stok fisik 13; layak jual 10; potensi kerugian 84000 (A+C). Penjualan 6 unit mengambil 4 dari A dan 2 dari B, total 76000 (4×10000 + 2×18000), sisa layak jual 4; restock 16. Untuk demo expired, gunakan fixture pengujian khusus dengan tanggal lampau atau Clock uji, jangan mengakali validasi stok masuk normal.
