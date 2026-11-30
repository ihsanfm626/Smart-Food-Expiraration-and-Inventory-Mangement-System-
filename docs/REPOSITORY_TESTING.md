# Pengujian Repository FreshStock

Pengujian disimpan di `src/test/java` dan menggunakan JUnit 5.11.4 yang sudah
tersedia pada `pom.xml`. Tidak ada penambahan dependency, schema, atau seed.

## Menjalankan melalui NetBeans

Pastikan proyek menggunakan JDK 23. Jalankan goal Maven berikut dari proyek
FreshStock melalui NetBeans (Run Maven / Goals), atau dari terminal direktori proyek:

```shell
mvn test
```

Perintah ini menjalankan `JdbcTransactionTest` tanpa database. Tes integrasi
database dilewati secara eksplisit, bukan dianggap lulus.

Untuk menjalankan seluruh tes, aktifkan Laragon/MySQL dan jalankan:

```shell
mvn test -Dfreshstock.integration=true
```

Untuk memilih tes melalui goal Maven NetBeans:

```shell
mvn test -Dtest=JdbcTransactionTest
mvn test -Dtest=RepositoryIntegrationTest -Dfreshstock.integration=true
```

Pada kolom Goals di NetBeans, masukkan bagian mulai `test`, tanpa awalan `mvn`.
Hasil tersedia pada jendela hasil pengujian/Output NetBeans dan
`target/surefire-reports/`. `Test File` juga dapat digunakan untuk tes unit;
tes integrasi tetap memerlukan system property `freshstock.integration=true`.

## Konfigurasi database

Konfigurasi tetap melalui `FRESHSTOCK_DB_URL`, `FRESHSTOCK_DB_USER`, dan
`FRESHSTOCK_DB_PASSWORD`. Default pengembangan: database `freshstock_pbo`
di `localhost:3306`, username `root`, password kosong. Jika mengubah environment
di luar aplikasi, buka ulang NetBeans agar prosesnya mewarisi nilai baru.
Jangan menulis kredensial pada file proyek, argumen Maven, atau laporan pengujian.

Pengujian hanya memakai database `freshstock_pbo` yang sudah diinisialisasi.
Tidak menjalankan schema.sql/seed.sql, membuat database, atau mengakses database lama.
Hentikan aktivitas tulis lain selama tes agar perbandingan snapshot akurat.

## Cakupan

| Class tes | Cakupan |
|---|---|
| `JdbcTransactionTest` | Koneksi yang sama, hasil callback, commit, rollback, kegagalan SQL/runtime/Error, kegagalan open/begin/commit/rollback/close, suppressed exception, serta guard autocommit/koneksi tertutup. Menggunakan simulasi Connection tanpa database. |
| `RepositoryIntegrationTest` | Enam repository: CRUD master, mapping subclass/kategori/batch/admin, urutan kandidat FEFO, perubahan saldo, generated ID, constraint/FK, SQL exception, header/detail IN-SALE-DISPOSAL, filter riwayat, snapshot nominal, dan atomic rollback/commit. Menggunakan MySQL langsung. |

Setiap tes integrasi mengambil snapshot SHA-256 isi keenam tabel sebelum tes.
Fixture memakai nama unik, password acak di-hash PBKDF2, dan hash tidak dicetak.
Transaksi tes biasa di-rollback pada `@AfterEach`, termasuk ketika assertion gagal.
Snapshot sesudah pengujian diperiksa melalui koneksi baru tanpa mencetak isi tabel.
Penghitung AUTO_INCREMENT MySQL dapat maju walaupun transaksi di-rollback;
perbandingan ini memverifikasi isi baris, bukan metadata penghitung ID.

Tes commit menggunakan satu kategori dengan nama unik. Kategori diverifikasi
dari koneksi lain, lalu dihapus melalui transaksi cleanup pada blok `finally`.
Snapshot keenam tabel kembali dibandingkan setelah cleanup. Tes kegagalan
detail memverifikasi bahwa header, detail yang sudah tersimpan, dan perubahan
saldo semuanya di-rollback oleh `JdbcTransaction`.

Tes ini memeriksa lapisan persistence. Algoritma service penjualan FEFO, disposal,
restock, login, serta GUI belum diimplementasikan atau dinyatakan sudah lulus.

## Kontrak penggunaan transaksi

```java
JdbcTransaction jdbc = new JdbcTransaction();
long transactionId = jdbc.execute(connection -> {
    // Semua operasi memakai connection ini. Kunci produk sebelum batch.
    // Validasi bisnis dan perakitan object dilakukan pemanggil/service.
    return transactionRepository.insert(connection, transaction);
});
```

Callback tidak boleh commit/rollback, menutup koneksi, atau mengubah autocommit.
Jangan menelan exception repository: biarkan mencapai `JdbcTransaction` agar
seluruh operasi dibatalkan. Method `TransactionRepository.insert` sudah menyimpan
header dan semua detail; jangan memanggil insert detail lagi untuk detail yang sama.
`TransactionDetailRepository.insert`/`insertAll` disediakan untuk akses detail
secara terpisah dalam transaksi pemanggil.

Harga `unitSalePrice` pada detail adalah harga akhir setelah diskon. Repository
menyimpan dan memuat snapshot apa adanya; subtotal tidak menerapkan diskon ulang.
Filter periode riwayat menggunakan awal inklusif dan akhir eksklusif. Untuk
satu hari penuh, gunakan tengah malam tanggal tersebut hingga tengah malam esoknya.

Jika commit berhasil tetapi penutupan koneksi gagal, exception tetap dilaporkan;
commit yang sudah selesai tidak dapat dibatalkan. Jangan mengulang transaksi
secara otomatis tanpa memeriksa hasilnya.

## Hasil yang sudah dijalankan — 30 November 2026

- JDK 23.0.2: seluruh source main/test lolos `--release 23 -Xlint:all -Werror`
  tanpa error, warning, atau diagnostik compiler pada validasi akhir.
- JUnit 5.11.4, mode default: 12 tes unit lulus, 11 tes integrasi dilewati.
- JUnit 5.11.4 dengan `freshstock.integration=true`: 23 tes dijalankan,
  23 lulus, 0 gagal/dilewati (12 unit, 11 integrasi MySQL).
- Harness regresi tahap 08A/08B/08C juga dijalankan ulang: masing-masing
  43, 76, dan 70 pemeriksaan lulus (189 pemeriksaan).
- Setiap pengujian database memverifikasi snapshot isi keenam tabel setelah
  rollback/cleanup melalui koneksi baru; tidak ada fixture tertinggal.
- Sepuluh dokumen/SQL asli diperiksa kembali dan hash-nya tetap identik dengan
  sumber `Pedoman Project PBO`. Pengujian tidak mencetak password/hash admin.

Validasi JUnit di atas dijalankan melalui JUnit Platform Launcher dari JAR yang
sudah tersedia pada cache lokal, bukan melalui Maven/NetBeans. Karena akses
compiler ke path cache Maven memunculkan AccessDeniedException saat penutupan JAR,
JAR yang sama disalin ke `target/validation-libs` untuk kompilasi dan pengujian akhir.
Tidak ada dependency baru diunduh atau perubahan pada pom.xml. Tes JUnit permanen
tetap berada di src/test/java dan dapat dijalankan ulang melalui perintah di atas.
