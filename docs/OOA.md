# OOA — Object-Oriented Analysis

## 2.1 Permasalahan
Persediaan makanan memiliki umur simpan yang berbeda. Pencatatan tanpa batch dapat menyulitkan pengelola mengetahui produk mana yang perlu dikeluarkan terlebih dahulu. Stok kedaluwarsa dan ketidaksesuaian penyimpanan dapat meningkatkan risiko kerugian. Pencatatan manual juga menyulitkan penentuan diskon dan kebutuhan pengadaan. Ini merupakan asumsi studi kasus, bukan hasil observasi lapangan.

## 2.2 Tujuan
Membangun sistem pengelolaan stok berbasis batch yang menyediakan pemantauan kedaluwarsa dan penyimpanan, FEFO, diskon dinamis, rekomendasi restock, estimasi potensi kerugian serta riwayat transaksi.

## 2.3 Aktor
Admin persediaan: mengakses semua fungsi setelah autentikasi. Tidak ada aktor pelanggan, supplier atau owner terpisah pada v1. Sistem adalah subjek use case, bukan aktor.

## 2.4 Aturan bisnis
Gunakan BR01–BR12 di project.md. Ketentuan tanggal, diskon, FEFO, penyimpanan, restock, dan kerugian harus identik dengan implementasi.

## 2.5 Kebutuhan fungsional
| ID | Kebutuhan | Kriteria keberhasilan |
|---|---|---|
| FR01 | Autentikasi admin | Kredensial benar masuk; salah ditolak |
| FR02 | Dashboard | Menampilkan stok dan ringkasan risiko terbaru |
| FR03 | Kelola produk | Tambah, ubah, cari, hapus bila diizinkan, nonaktifkan |
| FR04 | Kelola kategori | Tambah, ubah, hapus kategori yang belum dipakai |
| FR05 | Catat stok masuk | Batch dan transaksi IN tersimpan atomik |
| FR06 | Catat stok keluar | SALE memakai FEFO, DISPOSAL hanya batch tidak layak jual |
| FR07 | Pantau kedaluwarsa | Sisa hari dan status dihitung dari tanggal lokal |
| FR08 | Pantau penyimpanan | Ketidakcocokan kondisi simpan ditandai karantina |
| FR09 | Lihat prioritas penjualan | Batch layak jual diurutkan FEFO |
| FR10 | Hitung diskon dinamis | Harga per batch mengikuti tipe dan sisa hari |
| FR11 | Rekomendasikan restock | Saran muncul jika stok layak jual <= minimum |
| FR12 | Hitung potensi kerugian | Risiko dihitung per batch tanpa penghitungan ganda |
| FR13 | Lihat riwayat transaksi | Menampilkan IN/SALE/DISPOSAL dan detail |
| FR14 | Logout | Kembali ke login dan menutup sesi UI |

## 2.6 Kebutuhan nonfungsional
| ID | Kebutuhan | Target yang akan diuji |
|---|---|---|
| NFR01 | Usability | Label berbahasa Indonesia, validasi jelas dan navigasi konsisten |
| NFR02 | Integritas | Tidak ada stok negatif; kegagalan transaksi tidak mengubah sebagian data |
| NFR03 | Keamanan | Password di-hash, PreparedStatement, kredensial di luar repository |
| NFR04 | Maintainability | Model, service, repository, view/controller terpisah |
| NFR05 | Portabilitas lokal | Dapat dijalankan di laptop anggota dengan JDK 23 dan konfigurasi MySQL |

## 2.7 Use Case Diagram (PlantUML)
Salin kode ke PlantUML untuk merender. Tidak perlu membuat aktor baru hanya untuk menambah diagram.
```plantuml
@startuml
left to right direction
actor Admin
rectangle FreshStock {
  usecase "Login" as UC1
  usecase "Lihat Dashboard" as UC2
  usecase "Kelola Produk" as UC3
  usecase "Kelola Kategori" as UC4
  usecase "Catat Stok Masuk" as UC5
  usecase "Catat Penjualan" as UC6
  usecase "Catat Disposal" as UC7
  usecase "Pantau Kedaluwarsa" as UC8
  usecase "Pantau Penyimpanan" as UC9
  usecase "Lihat Prioritas FEFO" as UC10
  usecase "Hitung Diskon" as UC11
  usecase "Lihat Restock" as UC12
  usecase "Lihat Potensi Kerugian" as UC13
  usecase "Lihat Riwayat" as UC14
  usecase "Logout" as UC15
}
Admin -- UC1
Admin -- UC2
Admin -- UC3
Admin -- UC4
Admin -- UC5
Admin -- UC6
Admin -- UC7
Admin -- UC8
Admin -- UC9
Admin -- UC10
Admin -- UC12
Admin -- UC13
Admin -- UC14
Admin -- UC15
UC6 ..> UC10 : <<include>>
UC6 ..> UC11 : <<include>>
@enduml
```

## 2.8 Use Case Scenario
### UC05 — Catat Stok Masuk
- Aktor: Admin. Prasyarat: login, produk aktif tersedia.
- Alur utama: pilih produk; isi kode batch, expiry date, kondisi simpan, jumlah dan harga pokok; sistem validasi; simpan batch dan transaksi IN; tampilkan stok terbaru.
- Alternatif: kode duplikat, tanggal tidak valid, qty/harga tidak positif: tolak dengan pesan. Kondisi simpan tidak cocok: simpan sebagai karantina dan beri peringatan. Gagal database: rollback.
- Pascakondisi: stok fisik bertambah; stok layak jual hanya bertambah bila memenuhi BR04.

### UC06 — Catat Penjualan
- Aktor: Admin. Prasyarat: login dan produk aktif.
- Alur utama: pilih produk dan jumlah; sistem ambil batch layak jual, urut FEFO, hitung diskon per batch dan tampilkan preview; admin konfirmasi; sistem validasi ulang; simpan transaksi dan detail, kurangi stok; tampilkan hasil.
- Alternatif: stok kurang, batch kedaluwarsa/karantina, perubahan data antara preview dan konfirmasi: tolak atau minta preview baru; tidak ada perubahan stok. Kesalahan DB: rollback.
- Pascakondisi: stok berkurang sesuai alokasi, riwayat SALE tersedia.

### UC12 — Lihat Rekomendasi Restock
- Aktor: Admin. Prasyarat: login.
- Alur utama: buka halaman Smart Inventory; sistem menghitung stok layak jual per produk aktif; bandingkan minimum; hitung rekomendasi qty; tampilkan hasil.
- Alternatif: tidak ada produk memenuhi kondisi, tampilkan daftar kosong. Gagal DB: tampilkan pesan dan jangan tampilkan data lama sebagai data terbaru.
- Pascakondisi: rekomendasi terbaca; tidak ada perubahan stok atau pemesanan otomatis.

### UC07 — Catat Disposal
- Aktor: Admin. Prasyarat: login dan batch kedaluwarsa atau karantina tersedia.
- Alur utama: pilih batch, jumlah, konfirmasi; validasi status dan saldo; simpan DISPOSAL dan kurangi qty; tampilkan nilai disposal.
- Alternatif: batch layak jual, jumlah lebih besar dari saldo atau <=0: tolak. Gagal DB: rollback.
- Pascakondisi: stok fisik berkurang dan biaya disposal historis tercatat.

## 2.9 Kelas konseptual
Admin, Category, FoodProduct, InventoryBatch, StockTransaction dan TransactionDetail. Produk memiliki tipe FRESH/PACKAGED. Batch mempunyai tanggal, kuantitas, biaya dan kondisi penyimpanan. Transaksi terdiri dari satu atau beberapa detail pengeluaran/pemasukan batch.

## 2.10 Conceptual Class Diagram
```plantuml
@startuml
class Admin
class Category
class FoodProduct
class InventoryBatch
class StockTransaction
class TransactionDetail
Category "1" -- "0..*" FoodProduct : mengelompokkan
FoodProduct "1" -- "0..*" InventoryBatch : memiliki
FoodProduct "1" -- "0..*" StockTransaction
Admin "1" -- "0..*" StockTransaction : mencatat
StockTransaction "1" *-- "1..*" TransactionDetail
InventoryBatch "1" -- "0..*" TransactionDetail
@enduml
```
Diagram di atas masih konseptual, bukan struktur kode final. Diagram desain berada di OOD.md.
