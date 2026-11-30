-- FreshStock: data demonstrasi opsional, belum dijalankan.
-- Hanya untuk database baru freshstock_pbo setelah schema.sql berhasil.
-- Admin, produk, stok masuk dan transaksi demonstrasi dibuat melalui aplikasi
-- sesuai docs/DATABASE.md agar riwayat dan validasi stok tetap konsisten.
USE freshstock_pbo;
INSERT INTO categories (name) VALUES ('Minuman'), ('Makanan Kemasan'), ('Roti')
ON DUPLICATE KEY UPDATE name = categories.name;
