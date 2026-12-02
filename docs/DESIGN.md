# DESIGN — Pedoman GUI FreshStock

## Arah desain
Aplikasi desktop Swing yang sederhana dan rapi, bukan tiruan website. Gunakan komponen Swing standar agar mudah dibuat di NetBeans. FlatLaf opsional; jika gagal, gunakan Look and Feel sistem. Tidak perlu animasi, grafik kompleks atau custom painting.

## Visual
- Ukuran awal MainFrame 1200×760, minimum sekitar 1000×650; dapat di-resize. LoginFrame sekitar 420×420.
- Palet: background #F4F7F5, surface #FFFFFF, primary #216B49, text #1C3026, muted #607268, border #DFE7E1, warning #9A5800, danger #B42318. Tampilkan status dengan teks, bukan warna saja.
- Font SansSerif/Segoe UI 13–14, judul 22–24 bold. Padding 16–24, jarak antar komponen 8–16. Gunakan format Rp Indonesia dan tanggal dd-MM-yyyy pada UI.
- Layout: BorderLayout untuk frame, sidebar di WEST lebar sekitar 200, area utama CENTER menggunakan CardLayout. Form GridBagLayout atau GroupLayout. Gunakan JScrollPane untuk tabel. Hindari absolute layout.

## Navigasi dan isi
| Halaman | Isi dan interaksi |
|---|---|
| Login | Username, password, tombol Masuk, pesan gagal. JPasswordField. |
| Dashboard | Kartu jumlah produk aktif, stok fisik, stok layak jual, potensi kerugian; tabel batch prioritas dan produk perlu restock. |
| Produk | JTable SKU, nama, kategori, tipe, harga, min/target, syarat simpan, stok fisik, status aktif. Cari, tambah, edit, hapus atau nonaktifkan sesuai BR11. |
| Kategori | Tabel kategori, tambah/ubah/hapus yang belum digunakan. |
| Stok | Tab Stok Masuk, Penjualan, Disposal dan daftar batch. Form masuk: produk, kode, tanggal, kondisi simpan, qty, harga pokok. Penjualan: produk dan qty, preview alokasi/total, tombol konfirmasi. Disposal: batch dan qty, konfirmasi. |
| Smart Inventory | Tiga tab: Kedaluwarsa/FEFO dan diskon, Restock, Potensi Kerugian. Filter produk/status. |
| Riwayat | Header transaksi tanggal, tipe, produk, admin, jumlah dan total penjualan bila SALE; klik untuk detail batch dan snapshot harga. |
| Logout | Konfirmasi bila perlu, tutup sesi dan kembali ke LoginFrame. |

## Wireframe tekstual
```text
+----------------------+--------------------------------------------------+
| FreshStock           | Dashboard                            Admin       |
| D15                  | Ringkasan persediaan                             |
|                      | +----------+ +----------+ +----------+ +------+ |
| Dashboard            | | Produk   | | Fisik    | | Layak    | | Risiko| |
| Produk               | +----------+ +----------+ +----------+ +------+ |
| Kategori             |                                                  |
| Stok                 | Prioritas penjualan     | Rekomendasi restock     |
| Smart Inventory      | Tabel batch FEFO         | Tabel produk           |
| Riwayat              |                         |                        |
| Logout               |                                                  |
+----------------------+--------------------------------------------------+
```

## Komponen dan perilaku
JFrame, JPanel, JTable + AbstractTableModel/DefaultTableModel, JComboBox, JTextField, JPasswordField, JSpinner, JButton, JTabbedPane, JOptionPane. Gunakan LocalDate.parse dengan format input yang terdokumentasi (ISO yyyy-MM-dd atau parser dd-MM-yyyy yang ketat); contoh format harus terlihat di UI. Validasi input di service, beri feedback dekat form/dialog. Jangan menampilkan stack trace pada pengguna.

Setelah transaksi berhasil, refresh data dari DB dan perbarui dashboard ketika dibuka. Jika gagal, pertahankan input dan jangan tampilkan sukses. Disable tombol konfirmasi selama proses agar tidak double submit. Preview penjualan bukan transaksi tersimpan. Status HABIS, KEDALUWARSA, KARANTINA, PRIORITAS, MENDEKATI, PERHATIAN, AMAN sesuai project.md. Pada batch tidak layak jual, harga diskon tampil “Tidak dapat dijual”, bukan Rp0 sebagai harga jual.

## Prioritas implementasi
Buat layout yang berfungsi dahulu, lalu styling. NetBeans GUI Builder opsional untuk form; jika memilih GUI Builder, commit pasangan `.java` dan `.form`, jangan edit generated block manual. Jangan mengerjakan file GUI yang sama di dua branch secara bersamaan.
