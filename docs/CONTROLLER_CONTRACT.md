# Kontrak Service dan Controller FreshStock

Dokumen teknis untuk integrasi GUI berikutnya. Belum ada komponen Swing,
Main Application, atau akun administrator nyata yang dibuat pada tahap ini.

## Wiring dan sesi

Semua controller dalam satu jendela aplikasi harus memakai **instance AdminSession
yang sama**. Pembuatan controller tidak melakukan login atau bootstrap akun.

```java
AdminSession session = new AdminSession();
AuthController auth = new AuthController(session);
ProductController master = new ProductController(session);
InventoryController inventory = new InventoryController(session);
```

`AuthController.login(username, password)` mengembalikan identitas berupa
`SessionAdmin(id, username)`, tanpa password hash. Login gagal menghapus sesi
sebelumnya. `logout()` membatalkan sesi; hasil login/operasi baca lama tidak
ditampilkan bila generasi sesi sudah berubah. Jangan menyimpan password dalam
field View/controller atau log.

Operasi database yang sudah berjalan dapat selesai walaupun logout terjadi;
controller membuang hasil yang berasal dari sesi lama. Logout bukan pembatalan
transaksi yang sudah commit. GUI harus mengatur tombol dan pekerjaan yang sedang
berjalan sesuai panduan DESIGN.md.

## Hasil operasi

Semua aksi controller mengembalikan `ControllerResult<T>` dengan accessor:
`success()`, `data()`, `code()`, `message()`. Saat gagal, `data()` selalu null.

| Code | Makna |
|---|---|
| SUCCESS | Operasi selesai; gunakan data hasilnya. |
| VALIDATION_ERROR | Input/aturan bisnis ditolak, termasuk stok tidak cukup. |
| AUTH_REQUIRED | Belum login atau sesi sudah berubah. |
| AUTH_FAILED | Username/password tidak cocok. |
| DATA_ERROR | Operasi database gagal; pesan internal SQL tidak diteruskan ke GUI. |
| OPERATION_FAILED | Kegagalan operasi lainnya dengan pesan umum. |

Daftar kosong dan Optional.empty pada hasil sukses berarti tidak ada data,
bukan kegagalan database. Jangan menampilkan sukses ketika `success()` false.
Tidak ada controller yang menjalankan SQL atau memformat/menampilkan dialog.

## Method controller

| Class | Kontrak utama |
|---|---|
| AuthController | `login(String, String)`, `logout()`, `currentAdmin()` |
| ProductController | `loadCategories()`, `createCategory(String)`, `updateCategory(long, String)`, `deleteCategory(long)`; `loadProducts()`, `searchProducts(String)`, `findProduct(long)`, `createProduct(FoodProduct)`, `updateProduct(FoodProduct)`, `deleteProduct(long)`, `deactivateProduct(long)` |
| InventoryController | `loadDashboard()`, `loadSmartInventory(Long, BatchStatus)`, `loadBatches(Long, BatchStatus)`, `receiveStock(long, String, LocalDate, StorageType, int, BigDecimal)`, `previewSale(long, int)`, `sell(long, int)`, `dispose(long, int)`, `loadHistory(TransactionType, Long, LocalDateTime, LocalDateTime)`, `findTransaction(long)` |

Gunakan nilai bertipe Java, bukan angka/tanggal ambigu dalam String. Validasi
domain tetap berada pada model/service. ID admin untuk seluruh operasi stok
diambil dari sesi, bukan dari field input pengguna.

Alur penjualan: panggil `previewSale`, tampilkan DTO `SalePreview`, lalu
konfirmasi melalui `sell` dengan produk dan jumlah yang sama. Controller
menyimpan preview domain secara private dan hanya mengizinkan satu klaim
konfirmasi. Kegagalan/percobaan konfirmasi mengharuskan preview baru.
Preview dari sesi sebelumnya ditolak. Service tetap menghitung ulang dan
membandingkan alokasi, diskon, serta harga di bawah penguncian database.

Setelah mutasi berhasil, GUI dapat memanggil ulang dashboard/daftar/riwayat.
Panggil operasi yang mengakses database dari pekerjaan latar seperti SwingWorker
pada tahap GUI; controller ini bersifat sinkron dan tidak membuat thread Swing.

## Data yang siap ditampilkan

- `SmartInventoryService`: kontrak OOD `prioritize`, `sellableStock`,
  `recommendedRestock`, `potentialLoss`; tambahan `physicalStock`,
  `sellableStockTotal`, `nearExpiry`, `filter`, `describe`,
  `restockRecommendations`, `summarize`, `loadSmartInventory`.
- `BatchView` dan `RestockRecommendation` berisi nilai tampilan yang sudah
  dihitung. Harga diskon batch tidak layak jual adalah Optional.empty,
  sehingga GUI menampilkan "Tidak dapat dijual", bukan harga Rp0.
- Mendekati kedaluwarsa berarti stok positif dengan sisa 1-7 hari; batch
  karantina dapat juga mendekati tanggal kedaluwarsa. Penentuan status mengikuti
  prioritas model. Potensi kerugian menghitung setiap batch berisiko sekali,
  memakai unit cost dan termasuk stok produk nonaktif.
- Pada `loadSmartInventory(productId, status)`, filter produk berlaku untuk
  keseluruhan ringkasan. Filter status hanya menyaring daftar `batches`, agar
  stok layak jual dan restock tidak berubah hanya karena filter tampilan.
- `DashboardService.loadDashboard()` mengambil produk, kategori, batch, dan
  riwayat dalam satu transaksi baca. DashboardView berisi jumlah produk total/
  aktif, kategori, stok, jumlah setiap status, batch prioritas, produk mendekati
  kedaluwarsa, restock, risiko, serta ringkasan transaksi.
- `HistoryService`: `findAll`, `findById`, `findByFilter`, `describe`,
  `describeDetails`, `describeAll`, `summarize`. TransactionView/DetailView
  tidak mengekspos Admin/password hash. Harga dan jumlah pada detail berasal
  dari snapshot, bukan harga master atau saldo batch saat ini.
- Periode riwayat memakai awal inklusif dan akhir eksklusif. Total penjualan
  terpisah dari biaya disposal. Daftar/map pada DTO tidak dapat dimodifikasi.
- Angka agregat GUI memakai long. Method `sellableStock` bertipe int mengikuti
  OOD dan menolak overflow; `sellableStockTotal` menyediakan agregat long.

## Proyeksi tambahan untuk GUI (Prompt 12)

`InventoryController.loadProductStocks()` mengembalikan `ControllerResult<List<ProductStock>>`
yang terautentikasi. Setiap ProductStock berisi productId, physicalStock, dan sellableStock;
perhitungannya menggunakan kebijakan SmartInventoryService dalam satu transaksi baca.
`BatchView.potentialLoss` memuat nilai risiko per batch dari kebijakan yang sama,
sehingga View tidak menghitung ulang formula risiko. Kedua tambahan ini hanya membaca data.
Panduan entry point, konfigurasi lokal, dan pengujian GUI terdapat pada `GUI_RUNNING.md`.

## Pengujian terfokus

Jalankan goal berikut di NetBeans (tanpa awalan mvn pada kolom Goals):

```text
test -Dfreshstock.integration=true -Dtest=SmartInventoryServiceTest,DashboardServiceTest,HistoryServiceTest,ControllerTest,SmartServicesIntegrationTest
```

Tanpa property integrasi, 42 tes unit dijalankan dan 4 tes database dilewati.
Tes dataset kosong dilakukan tanpa mengosongkan database asli. Tes integrasi
menggunakan fixture sementara dari helper yang tersedia, tanpa bootstrap akun
nyata; cleanup diverifikasi dengan snapshot isi keenam tabel. Penghitung
AUTO_INCREMENT MySQL dapat maju meskipun isi baris sudah kembali identik.

Validasi pada 30 November 2026: seluruh main/test lolos JDK 23.0.2 dengan
`--release 23 -Xlint:all -Werror`; 46 tes JUnit terfokus dijalankan, 46 lulus,
0 gagal, 0 dilewati (42 unit dan 4 MySQL). Validasi agen memakai JUnit Platform
Launcher dari JAR lokal yang sudah tersedia, bukan hasil Maven/NetBeans.
Regresi penuh tidak dijalankan pada tahap ini.
