# TESTING — Rencana pengujian FreshStock

Status semua kasus: **BELUM DIUJI**. Tabel adalah rencana, bukan hasil. Isi hasil aktual, status PASS/FAIL, tanggal, dan bukti setelah menjalankan aplikasi. Gunakan DB khusus uji dengan data fixture dan reset antar kasus agar hasil dapat direproduksi. Gunakan Clock tetap untuk perhitungan tanggal, T = tanggal lokal pada uji. Untuk integration test rollback, gunakan DB uji saja.

## Skenario
| ID | Skenario/input | Hasil yang diharapkan | Aktual/status |
|---|---|---|---|
| TC01 | Login admin dengan password benar, lalu salah | Benar membuka dashboard, salah ditolak | Belum diuji |
| TC02 | Tambah produk valid lalu SKU sama | Data pertama tersimpan; duplikat ditolak | Belum diuji |
| TC03 | Ubah harga master setelah transaksi | Harga baru berlaku ke depan; detail lama tidak berubah | Belum diuji |
| TC04 | Stok masuk batch qty 4, expiry T+2, cost 12000, simpan cocok | Batch dan IN tercatat, stok fisik dan layak jual +4 | Belum diuji |
| TC05 | Stok masuk qty 0, expiry T, atau batch code duplikat (uji terpisah) | Setiap input invalid ditolak, stok tidak berubah | Belum diuji |
| TC06 | Batch FS001 actual ROOM, required CHILLER, qty 3, expiry T+3 | Karantina; stok fisik +3, stok layak jual tidak bertambah | Belum diuji |
| TC07 | Batch expiry T dan T-1 (fixture) | Kedaluwarsa; tidak masuk FEFO, tidak bisa dijual | Belum diuji |
| TC08 | FRESH 20000; days 15,14,8,7,4,3,1 | Diskon 0,10,10,25,25,50,50%; harga sesuai | Belum diuji |
| TC09 | PACKAGED 10000; days 15,14,8,7,4,3,1 | Diskon 0,5,5,15,15,30,30%; harga sesuai | Belum diuji |
| TC10 | Data FS001 A=4 T+2, B=6 T+10, C=3 karantina; jual 6 | FEFO A4+B2; total 76000; A0 B4 C3 | Belum diuji |
| TC11 | Data FS001 awal; jual 11 (layak jual 10) | Ditolak seluruhnya, tidak ada mutasi stok/riwayat | Belum diuji |
| TC12 | Batch layak jual dengan expiry sama, ID 1 dan 2 | ID 1 dahulu | Belum diuji |
| TC13 | Stok layak jual 5, min 5 target 20; lalu stok 6 | Rekomendasi 15 pada stok 5; tidak ada saran pada 6 | Belum diuji |
| TC14 | Data FS001 awal A+B+C seperti DATABASE.md | Fisik 13, layak jual 10, potensi kerugian 84000 | Belum diuji |
| TC15 | Batch C karantina qty 3 cost 12000; disposal 2 | Saldo C1, nilai disposal 24000, tanpa omzet | Belum diuji |
| TC16 | Disposal batch layak jual atau qty lebih dari saldo | Ditolak; data tidak berubah | Belum diuji |
| TC17 | Simulasikan kegagalan insert detail sesudah update stok | Rollback header, detail dan saldo; tidak ada data parsial | Belum diuji |
| TC18 | Preview penjualan, kemudian ubah harga/kurangi batch dari transaksi lain sebelum konfirmasi | Preview lama ditolak, minta preview ulang | Belum diuji |
| TC19 | Hapus kategori/produk yang sudah direferensikan | Ditolak; riwayat utuh | Belum diuji |
| TC20 | Restart aplikasi, buka riwayat dan dashboard | Data tersimpan tetap ada, tanggal/status dihitung ulang | Belum diuji |
| TC21 | Logout | Kembali login; tidak dapat mengakses panel sebelumnya | Belum diuji |
| TC22 | Harga 9999, PACKAGED 5 hari (15%) | Harga setelah diskon 8499 (HALF_UP) | Belum diuji |
| TC23 | Jalankan di laptop anggota lain dengan konfigurasi DB lokal | Aplikasi terbuka dan fungsi dasar berjalan | Belum diuji |

## Matriks kebutuhan
FR01→TC01; FR02→TC14/20; FR03→TC02/03/19; FR04→TC19 (tambahkan uji CRUD kategori aktual); FR05→TC04/05; FR06→TC10/11/15/16/17/18; FR07→TC07/08/09; FR08→TC06; FR09→TC10/12; FR10→TC08/09/22; FR11→TC13; FR12→TC14/15; FR13→TC03/20; FR14→TC21. NFR02→TC11/17/18; NFR05→TC23. NFR01 diuji dengan review navigasi dan feedback form; NFR03 melalui review hash dan PreparedStatement serta pemeriksaan tidak ada secret di Git; NFR04 melalui review package/kelas.

## Bukti untuk BAB V
Catat tanggal, build/commit, versi JDK/DB, input, expected, actual, PASS/FAIL dan lokasi screenshot untuk kasus yang benar-benar dijalankan. Screenshot penting: dashboard, input batch, penjualan multi-batch beserta diskon, penolakan stok kurang, karantina/kedaluwarsa, restock, kerugian dan riwayat. Minimal 10 skenario sesuai soal, disarankan seluruh kasus relevan.

Persentase kelulusan = jumlah PASS / jumlah skenario yang benar-benar dijalankan × 100%. Laporkan juga jumlah yang belum diuji dan bug yang masih terbuka. Jangan mengarang angka hasil atau screenshot.
