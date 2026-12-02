# Menjalankan GUI FreshStock

Main Class: `id.ac.unsil.freshstock.FreshStock`, pada `src/main/java/id/ac/unsil/freshstock/FreshStock.java`.

Gunakan JDK 23 dan buka proyek Maven melalui NetBeans. Pastikan Laragon/MySQL berjalan dan database `freshstock_pbo` sudah berisi schema proyek. Pilih **Run Project (F6)**; main class juga sudah ditetapkan pada properti Maven `exec.mainClass` dan manifest JAR. NetBeans menjalankan aplikasi beserta dependency Maven. JAR biasa bukan fat JAR; menjalankan JAR secara terpisah tetap memerlukan dependency pada classpath.

## Konfigurasi lokal

Koneksi menggunakan `FRESHSTOCK_DB_URL`, `FRESHSTOCK_DB_USER`, dan `FRESHSTOCK_DB_PASSWORD` bila diisi. Default lokal mengikuti ConnectionFactory: `jdbc:mysql://localhost:3306/freshstock_pbo`, pengguna `root`, password kosong. Jangan menyimpan kredensial dalam source code, pom, screenshot, atau file proyek.

Jika belum ada administrator, isi environment variable `FRESHSTOCK_ADMIN_PASSWORD` melalui pengaturan environment Windows sebelum membuka NetBeans. Tutup dan buka kembali NetBeans agar menerima environment terbaru. Saat aplikasi normal dijalankan, AuthService membuat akun pertama dengan username `admin` dan hash bersalt. Password harus memenuhi validasi PasswordHasher. Jika administrator sudah ada, bootstrap tidak membuat ulang atau meresetnya dan variable awal tidak diperlukan. Tidak tersedia password bawaan. Pengujian GUI memakai bootstrap tiruan dalam memori dan tidak membuat akun nyata.

## Alur antarmuka

Login membuka Dashboard. Sidebar menyediakan Produk, Kategori, Stok & Transaksi, Smart Inventory, dan Riwayat. Pada Stok & Transaksi tersedia daftar batch, stok masuk, penjualan, dan disposal. Buat **Preview FEFO** sebelum konfirmasi penjualan. Perubahan produk/jumlah atau perpindahan halaman membatalkan preview tampilan. Controller memvalidasi ulang preview dan stok saat konfirmasi. Logout mengakhiri sesi; operasi yang masih berjalan harus selesai dahulu.

Tanggal input menggunakan `dd-MM-yyyy`. Harga input berupa rupiah utuh tanpa pemisah, misalnya `20000`; output memakai format Rupiah. Filter akhir periode riwayat bersifat inklusif dan diterjemahkan menjadi batas eksklusif hari berikutnya sesuai kontrak controller. Kolom tabel dapat diurutkan; tabel lebar menyediakan scroll horizontal. Penghapusan master dan transaksi memerlukan konfirmasi.

## Pengujian terfokus melalui NetBeans

Klik kanan proyek → **Run Maven → Goals**:

```text
test -Pgui-validation
```

Profil tersebut memakai JDK release 23, `-Xlint:all -Werror`, dan membatasi eksekusi JUnit pada pengujian View yang baru. Untuk memaksa kompilasi ulang melalui Maven tanpa mengulang regresi: `clean test -Pgui-validation`.

Tes baru menguji input, tabel, background worker/EDT, error, sesi, pembatalan preview, empty state, startup yang diinjeksi, serta render semua menu dan tab. Semua fixture berada dalam memori; tidak ada operasi database. Tes frame dilewati otomatis pada lingkungan headless. Render komponen disimpan di `target/gui-smoke/` untuk inspeksi; ini bukan pengganti pengujian transaksi nyata.

Validasi tahap 12: JDK 23.0.2, seluruh 60 source main dan 21 source test berhasil dikompilasi dengan `--release 23 -Xlint:all -Werror`. Maven menghasilkan BUILD SUCCESS; 29 tes baru lulus, 0 gagal/error/dilewati. Smoke test Swing berjalan pada desktop Windows dengan fixture memori; render komponen diperiksa pada ukuran awal dan minimum. Akun nyata tidak dibuat, SQL tidak dijalankan oleh tes ini, dan regresi menyeluruh tidak diulang. Karena pembatasan akses cache pada lingkungan agen, Maven dijalankan offline memakai salinan artifact yang sudah tersedia di `target/gui-maven-cache`, tanpa unduhan dependency.

## Pemeriksaan manual lanjutan

Di NetBeans, periksa login gagal/berhasil dan logout, tampilan pada skala layar Windows yang digunakan, dialog tambah/edit/hapus, scrolling, filter, serta stok masuk → preview penjualan beberapa batch → konfirmasi → riwayat. Uji disposal dan koneksi gagal dengan fixture terisolasi sesuai pedoman pengujian database; jangan memakai atau menghapus data asli. Audit dan regresi penuh dilakukan pada tahap berikutnya.
