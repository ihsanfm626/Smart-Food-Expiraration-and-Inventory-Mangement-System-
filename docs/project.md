# PROJECT — Spesifikasi FreshStock v1.0

## Identitas dan tujuan
- Tema resmi: D15 — Smart Food Expiration and Inventory Management System.
- Judul usulan yang dipakai: FreshStock: Smart Food Expiration and Inventory Management System Berbasis Pemrograman Berorientasi Objek.
- Pengguna: satu peran Admin persediaan minimarket. Aplikasi lokal untuk satu toko.
- Tujuan: mencatat persediaan per batch, mendahulukan produk yang paling cepat kedaluwarsa, menghitung diskon, memberikan saran pengadaan dan estimasi kerugian.
- Stack: Java JDK 23, VS Code (NetBeans opsional), Swing, MySQL (Laragon), JDBC, Maven, MVC sederhana, GitHub, PlantUML. FlatLaf 3.4.1, MySQL Connector/J 8.4.0, JUnit 5.11.4.

## Ketentuan dosen (naskah Soal UAS PBO 2026, hlm. 1–2 dan 4)
OOA: masalah/tujuan, aktor/aturan bisnis, minimal 8 kebutuhan fungsional dan 3 nonfungsional, Use Case Diagram dan minimal 3 scenario, objek/kelas konseptual serta Conceptual Class Diagram.
OOD: Design Class Diagram minimal 6 kelas, atribut/method/visibility/relasi, minimal 3 Sequence Diagram dan 2 Activity Diagram, rancangan UI dan penyimpanan data.
OOP: aplikasi berjalan, class, object, constructor, encapsulation, inheritance, polymorphism, abstraction, relasi objek, exception handling, collection, logika bisnis dan minimal 10 pengujian. Laporan, presentasi dan video sesuai README.md.

## Ruang lingkup
Wajib v1: login, dashboard, kategori, produk, batch stok masuk, penjualan/stok keluar, pemantauan kedaluwarsa dan kondisi simpan, FEFO, diskon dinamis, restock, potensi kerugian, riwayat. Satu produk dapat mempunyai beberapa batch dengan tanggal dan harga pokok berbeda. Stok berasal dari jumlah batch, tidak diinput ulang di master produk.

Di luar cakupan: e-commerce, pembayaran, barcode scanner, multi-cabang, AI/ML, sensor IoT, notifikasi eksternal, deployment web dan role tambahan. Penjualan di sini hanya pencatatan stok keluar; bukan sistem kasir penuh.

## Aturan bisnis (usulan kelompok untuk dikonfirmasi)
| ID | Aturan |
|---|---|
| BR01 | Produk mempunyai SKU unik, kategori, tipe FRESH/PACKAGED, harga jual, stok minimum, target stok dan syarat penyimpanan ROOM/CHILLER/FREEZER. Kategori wajib ada. |
| BR02 | Stok masuk membuat batch baru: kode batch unik per produk, tanggal kedaluwarsa, penyimpanan aktual, jumlah positif dan harga pokok positif. Tanggal kedaluwarsa harus setelah hari pencatatan. Penyimpanan berbeda boleh dicatat sebagai karantina, bukan layak jual. |
| BR03 | Sisa hari = ChronoUnit.DAYS.between(hariIni, expiryDate) menggunakan tanggal lokal Asia/Jakarta. Tanggal sama atau terlewati (<=0) dianggap kedaluwarsa dan diblokir dari penjualan. Ini asumsi simulasi UAS. |
| BR04 | Batch layak jual bila sisa hari > 0, jumlah > 0, dan penyimpanan aktual cocok dengan syarat produk. Ketidakcocokan diberi status KARANTINA; kondisi bukan hasil pemeriksaan sensor atau jaminan keamanan pangan. |
| BR05 | FEFO: urut batch layak jual berdasarkan tanggal kedaluwarsa ASC lalu ID batch ASC. Penjualan boleh mengambil beberapa batch. Bila total layak jual kurang dari permintaan, tolak seluruh transaksi. |
| BR06 | Diskon otomatis berbeda menurut tipe produk dan sisa hari; hanya batch layak jual. Gunakan tabel diskon di bawah. Harga setelah diskon dibulatkan ke rupiah utuh HALF_UP. |
| BR07 | Restock jika total stok layak jual <= minStock. Rekomendasi qty = max(0, targetStock - stokLayakJual); targetStock > minStock >= 0. Tidak ada pemesanan otomatis. |
| BR08 | Potensi kerugian stok saat ini = jumlah tersisa × harga pokok per batch untuk batch dengan sisa hari <= 7 atau penyimpanan tidak cocok. Batch hanya dihitung sekali. Bukan prediksi statistik, bukan kehilangan omzet atau kerugian aktual. |
| BR09 | Pengeluaran barang kedaluwarsa/karantina menggunakan DISPOSAL, bukan SALE; menurunkan stok fisik, tidak menghasilkan pendapatan. Nilai disposal historis = qty × harga pokok snapshot. Batch normal yang belum berisiko tidak bisa dibuang pada v1; disposal hanya batch kedaluwarsa atau penyimpanan tidak cocok. |
| BR10 | Stok tidak boleh negatif. Header transaksi, detail dan perubahan stok harus atomik (commit/rollback). Riwayat tidak diedit/dihapus melalui UI. |
| BR11 | Produk/kategori/batch yang telah direferensikan transaksi tidak dihapus permanen. Penghapusan hanya untuk data master yang belum dipakai; produk nonaktif dapat dinonaktifkan jika semua stoknya nol. SKU dan tipe/syarat penyimpanan tidak boleh berubah setelah batch pertama; nama, harga dan batas stok dapat diubah. |
| BR12 | Satu peran admin; setup akun demo pertama menggunakan password dari variabel lingkungan. Simpan hash PBKDF2 dengan salt acak, bukan password polos; autentikasi lokal, tanpa pendaftaran publik. |

### Tabel diskon dinamis
| Sisa hari | FRESH | PACKAGED |
|---|---:|---:|
| >14 | 0% | 0% |
| 8–14 | 10% | 5% |
| 4–7 | 25% | 15% |
| 1–3 | 50% | 30% |
| <=0 | Diblokir | Diblokir |

Perbedaan tipe sengaja dipilih agar polymorphism bermakna, bukan ketentuan dosen. `FoodProduct.discountPercent(long)` mengembalikan 0 untuk hari <=0; service wajib memblokir penjualan, bukan menggunakan 0 sebagai izin. Harga diskon = harga jual × (100 - persen)/100. Contoh FRESH Rp20.000, 5 hari: 25%, Rp15.000/unit. Potensi kerugian terpisah dari diskon dan dihitung dengan harga pokok.

### Status batch
Jika qty=0: HABIS. Jika sisa hari<=0: KEDALUWARSA. Jika penyimpanan tidak cocok: KARANTINA. Selain itu 1–3 hari PRIORITAS, 4–7 MENDEKATI, 8–14 PERHATIAN, >14 AMAN. Dashboard menampilkan status dengan prioritas tersebut; penghitungan risiko mengikuti BR08.

## Prinsip pengembangan
Gunakan nama yang sama dengan OOD/DATABASE. Aturan bisnis hanya di service/model, tidak digandakan di GUI maupun SQL. Tanggal dan harga dihitung di Java (LocalDate, BigDecimal). Gunakan PreparedStatement dan try-with-resources. Jangan tambah fitur sebelum semua fitur tema D15 berjalan. Perubahan kontrak disepakati tiga anggota dan dicatat di commit.
