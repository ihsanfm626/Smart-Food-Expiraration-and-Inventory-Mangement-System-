# Audit teknis FreshStock — Prompt 12R-A

Tanggal: 30 November 2026. Workspace: Project PBO. Audit ini tidak memperbaiki implementasi. Source produksi, source pengujian permanen, pom, schema, dan seed tidak diubah. Tidak ada operasi Git, bootstrap akun nyata, atau operasi tulis pada MySQL.

## Kesimpulan dan batas bukti

Ditemukan **14 temuan: 3 P1, 9 P2, dan 2 P3**. Temuan mencakup bug yang direproduksi, kekurangan antarmuka, dan risiko yang dibuktikan lewat simulasi atau penelusuran kode. Ini bukan pernyataan bahwa 14 fitur gagal total.

Akar masalah utama adalah parsing jumlah yang permisif, state GUI yang tidak dibatalkan secara utuh, hasil penyimpanan yang tercampur dengan hasil refresh, serta penanganan error yang tidak membedakan transaksi sudah commit dari transaksi belum berhasil. Rumus inti tidak boleh diubah untuk menutupi masalah tampilan ini.

Pemeriksaan langsung pada data saat audit menghasilkan stok fisik 41, stok layak jual 41, dan potensi kerugian Rp2.500. Agregat DashboardService, SmartInventoryService, dan proyeksi stok produk cocok. Sebanyak 32 pemeriksaan domain terpisah juga lulus. Hasil tersebut tidak menjamin semua skenario produksi benar.

Prioritas: **P1** berpotensi memengaruhi kuantitas/nominal atau menyebabkan pengulangan transaksi; **P2** memengaruhi konsistensi, pemulihan, kelengkapan, atau skalabilitas; **P3** memengaruhi kemudahan penggunaan. Bukti dibedakan menjadi reproduksi runtime dengan fixture memori, inspeksi render, pembacaan MySQL, simulasi kegagalan JDBC, dan review statis. Operasi CRUD/tulis melalui GUI dengan MySQL nyata tidak dilakukan; pengujian integrasi tulis sengaja tidak diaktifkan agar data asli tetap utuh.

## Daftar temuan

| ID | Prioritas | Masalah | Bukti |
|---|---|---|---|
| A01 | P1 | Input jumlah tidak valid diterima sebagai bilangan berbeda | Runtime |
| A02 | P1 | Penyimpanan sukses dan kegagalan refresh tidak dibedakan kepada pengguna | Runtime/simulasi controller |
| A03 | P1 | Kegagalan close setelah commit dilaporkan sebagai kegagalan operasi biasa | Simulasi JDBC dan review alur |
| A04 | P2 | Cache lama dan ringkasan tetap dapat digunakan setelah refresh gagal | Runtime dan review state |
| A05 | P2 | Total potensi kerugian dan rincian memakai cakupan filter berbeda | Runtime |
| A06 | P2 | Tombol pemulihan login terpotong pada ukuran minimum | Render |
| A07 | P2 | Refresh baru dibuang saat worker sibuk; tidak ada invalidasi data antarmenu | Runtime mekanisme worker dan review alur |
| A08 | P2 | Default penyimpanan stok masuk dapat menyebabkan karantina tanpa peringatan khusus | Runtime dan review form |
| A09 | P2 | Form edit menawarkan perubahan atribut yang sebenarnya sudah terkunci | Review form dan guard database |
| A10 | P2 | Hasil disposal dan arti subtotal transaksi selain SALE tidak disajikan jelas | Review dan pemeriksaan kontrak subtotal |
| A11 | P2 | Pemuatan riwayat/dashboard memiliki query berulang dan tidak dibatasi | Pengukuran MySQL read-only dan review |
| A12 | P3 | Refresh mereset sorting/lebar tabel; kolom penting sulit terlihat | Runtime dan render |
| A13 | P3 | Header detail riwayat memotong identitas/waktu ketika nama panjang | Render |
| A14 | P2 | Exception pada callback View lolos di EDT dengan status “Data siap.” | Injeksi kegagalan callback |

### A01 — Parsing jumlah mengubah input tanpa penolakan

Lokasi: `src/main/java/id/ac/unsil/freshstock/view/UiSupport.java:67` dan seluruh pemakaian `quantity()` pada form stok serta batas stok produk.

Reproduksi: isi editor spinner dengan `1.5`, `1,5`, atau `1abc`, lalu panggil jalur pembacaan jumlah yang dipakai tombol Simpan/Preview. Pada locale lingkungan audit, hasilnya masing-masing **1, 15, dan 1**, tanpa ValidationException. Input 0, -1, dan 2147483648 ditolak dalam probe yang sama.

Akar: `commitEdit()` memakai formatter bawaan NumberEditor yang menerima sebagian/pola angka locale; sesudahnya `Number.intValue()` dipercaya. Service menerima int yang sudah salah dan tidak dapat memulihkan teks asli. Ini dapat mengubah stok masuk, jumlah penjualan/disposal, minStock, atau targetStock. Hasil parsing dapat berbeda menurut locale, tetapi teks invalid tetap tidak boleh diterima diam-diam. Arah perbaikan: parser bilangan bulat penuh dengan pemeriksaan batas, sebelum input diteruskan sebagai int. Belum diterapkan.

### A02 — Penyimpanan sukses terlihat sebagai kegagalan ketika refresh gagal

Lokasi: `view/StockPanel.java:64`, `:89`, `:104`; pola sejenis pada callback penyimpanan master.

Reproduksi terkontrol: controller penyimpanan mengembalikan success, kemudian pembacaan daftar produk saat refresh mengembalikan DATA_ERROR. Teramati satu pemanggilan penyimpanan, kode batch sudah dikosongkan, dan pesan yang tersisa hanya kegagalan refresh. Tidak ada tanda terima/ID hasil penyimpanan yang ditampilkan.

Akar: DTO transaksi hasil operasi dibuang; callback langsung menghapus input/preview lalu memanggil refresh pada status yang sama. Akibatnya pengguna tidak dapat membedakan “sudah tersimpan, daftar gagal dimuat” dan “belum tersimpan”. Pesan DATA_ERROR produksi mengajak mencoba kembali. Penjualan/disposal ulang berisiko mencatat maksud pengguna dua kali. Duplikasi nyata tidak dibuat selama audit. Arah perbaikan: pertahankan hasil transaksi dan status commit secara terpisah dari status pembacaan ulang.

### A03 — Commit sukses tertutup oleh error penutupan koneksi

Lokasi: `config/JdbcTransaction.java:42`, `:46`, `:56`; `controller/ControllerSupport.java` pemetaan DataAccessException ke DATA_ERROR.

Tes yang benar-benar dijalankan: `JdbcTransactionTest.closeFailureAfterCommitIsReportedWithoutFalseRollback`. Urutan simulasi adalah begin → commit → close gagal. Implementasi melempar DataAccessException setelah commit berhasil. Controller kemudian mengubahnya menjadi pesan umum “Operasi database gagal. Periksa koneksi lalu coba kembali.”

Rollback biasa dan pemeliharaan penyebab/suppressed exception telah ditangani. Masalahnya adalah penyampaian hasil setelah commit: error close tidak membatalkan data yang sudah tersimpan. Tidak ada status hasil khusus atau rekonsiliasi sebelum anjuran mengulang. Arah perbaikan: bedakan kegagalan sebelum commit, kegagalan setelah commit diketahui sukses, dan hasil commit yang tidak diketahui; jangan menyamakan semuanya dengan aman untuk diulang. Simulasi tidak membuktikan bahwa kegagalan close sedang terjadi pada server pengguna.

### A04 — State lama muncul kembali setelah pembacaan gagal

Lokasi: `view/ProductPanel.java:47`, `:63`; `view/StockPanel.java:123`, `:145`; `SmartInventoryPanel.refresh()` dan `HistoryPanel.refresh()`.

Reproduksi produk: muat satu produk, paksa refresh gagal, tabel menjadi kosong, lalu ubah filter jenis. Tabel kembali menampilkan satu baris dari cache lama tanpa pembacaan berhasil. Reproduksi batch: setelah refresh gagal, pilihan disposal lama masih berisi satu batch; pencarian memunculkan kembali baris lama.

Akar: yang dikosongkan hanya model tabel; field `products`, `batches`, pilihan disposal, dan sejumlah label agregat tidak diinvalidasi. Pada Smart Inventory, angka stok/risiko lama tetap terlihat; pada Riwayat, total lama tetap terlihat saat daftar dikosongkan. Data lama tidak selalu diberi tanggal atau penanda stale. Service tetap memvalidasi transaksi sehingga temuan ini bukan bukti stok negatif. Arah perbaikan: state loading/error/ready yang utuh dan kontrol aksi yang sesuai; bila mempertahankan cache, tandai jelas usia dan kegagalan pemuatannya.

### A05 — Rincian risiko tidak menjelaskan total risiko

Lokasi: `view/SmartInventoryPanel.java:55`, `:56`; kontrak `SmartInventoryService.loadSmartInventory()`.

Reproduksi: fixture berisi batch berisiko Rp48.000. Pilih status AMAN sehingga daftar batch terfilter kosong. Label risiko tetap Rp48.000, sedangkan tabel rincian risiko berisi nol baris.

Akar: angka memakai `view.potentialLoss()` yang mencakup seluruh batch produk terpilih, tetapi tabel risiko memakai `view.batches()` yang sudah terfilter status. Kontrak service secara eksplisit membatasi filter status pada daftar batch agar agregat/restock tidak berubah. Formula BR08 benar pada probe ini; pemakaian DTO oleh View yang membuat penjelasan total tidak konsisten. Arah perbaikan: selaraskan sumber rincian dengan cakupan agregat atau jelaskan total dan subtotal terfilter secara terpisah tanpa mengubah BR08.

### A06 — Pemulihan login sulit diakses pada ukuran minimum

Lokasi: `view/LoginFrame.java:25`, `:37`, `:38`, `:51`.

Reproduksi: frame 420×500, bootstrap tiruan mengembalikan pesan environment belum diisi. Render menunjukkan area tombol menyusut/terpotong; “Coba persiapan lagi” tidak terbaca/terjangkau secara normal dan pesan panjang menjadi elipsis. Bukti: `target/audit-12ra/login-error-minimum.png`.

Akar: branding dan status berukuran tetap mengambil ruang BorderLayout; form tengah BoxLayout tidak cukup menampung tambahan tombol retry pada kondisi gagal. Tidak ada scroll atau penyesuaian ukuran minimum menurut state. Ini terlewat karena tes ukuran minimum sebelumnya berfokus pada MainFrame dan login normal, bukan bootstrap gagal.

### A07 — Permintaan refresh baru hilang dan menu dapat menampilkan snapshot lama

Lokasi: `view/UiContext.java:55`; `view/MainFrame.showPage()`; callback mutasi pada `StockPanel`.

Probe worker mengirim dua pekerjaan baca pada owner yang sama ketika yang pertama ditahan latch: hanya satu dieksekusi. Ini melindungi double-submit, tetapi mekanisme yang sama juga membuang refresh baru tanpa antrean atau penanda permintaan terbaru. Beberapa `refresh()` sudah mengosongkan tampilan sebelum pemanggilan tersebut ditolak.

Risiko tambahan dari alur kode: sidebar tetap dapat dipakai saat operasi stok berlangsung. Pengguna dapat membuka Dashboard sebelum commit; dashboard membaca keadaan lama, sedangkan callback mutasi hanya merefresh StockPanel. Dashboard yang sedang aktif tidak menerima invalidasi setelah commit. Race stok-versus-dashboard ini ditelusuri dari kode, belum diinjeksi menggunakan transaksi MySQL nyata. Arah perbaikan: bedakan pencegahan mutasi ganda dengan penjadwalan ulang pembacaan dan invalidasi hasil antarmenu setelah mutasi.

### A08 — Form penerimaan mudah mencatat kondisi simpan yang tidak disengaja

Lokasi: `view/StockPanel.java:26`, `incomingPage()`, pengisian pilihan produk pada `refresh()`.

Reproduksi: produk CHILLER terpilih, tetapi pilihan penyimpanan aktual masih ROOM. Form tidak menampilkan syarat simpan produk di dekat pilihan tersebut. Klik Simpan langsung meneruskan transaksi; tidak ada konfirmasi khusus ketidakcocokan atau pemberitahuan hasil “batch karantina”. Hanya ada petunjuk umum.

Mencatat actual ROOM untuk produk CHILLER memang sah sebagai karantina menurut BR02; ini bukan bug validasi domain. Masalahnya default dan feedback memungkinkan kesalahan operasional. Arah perbaikan: tampilkan syarat produk, perlakukan default secara jelas, dan konfirmasi/peringatkan ketidakcocokan yang disengaja. Jangan memaksa semua FRESH menjadi CHILLER atau semua PACKAGED menjadi ROOM karena dokumen tidak menetapkan aturan tersebut.

### A09 — Form edit tidak mencerminkan atribut yang terkunci

Lokasi: `view/ProductPanel.java:92`, `:96`; `repository/ProductRepository.update()` dan `service/ProductService.update()`.

SKU, jenis, dan syarat simpan selalu editable di dialog, meskipun produk sudah mempunyai batch. Checkbox aktif juga selalu dapat diubah meskipun stok fisik masih positif. Guard repository menolak perubahan tersebut, tetapi pesan penolakannya menggabungkan beberapa alasan. Pengguna baru mengetahui aturan setelah menekan Simpan.

Akar: kontrak edit tidak menyediakan kemampuan/alasannya bagi View, dan form memakai satu set kontrol untuk semua keadaan produk. Teks petunjuk tidak menggantikan state kontrol yang sesuai. Tidak ditemukan bypass terhadap guard BR11 melalui View. Arah perbaikan: sampaikan kemampuan edit dari controller/service dan tampilkan alasan terkunci secara spesifik; tetap pertahankan validasi pada service/database.

### A10 — Nilai disposal dan arti subtotal historis kurang jelas

Lokasi: `view/StockPanel.java:104`; `view/HistoryPanel.java:61`; `model/TransactionDetail.subtotal()`.

OOA UC07 meminta nilai disposal ditampilkan setelah pencatatan. Callback disposal membuang TransactionView dan hanya merefresh daftar. Detail riwayat memakai kolom bernama “Subtotal” untuk semua jenis, padahal DTO subtotal adalah **subtotal penjualan**. Untuk IN/DISPOSAL, unitSalePrice dan subtotal bernilai nol sesuai kontrak, sementara biaya historis qty × unitCost tetap positif pada ringkasan bawah.

Probe domain memastikan subtotal disposal nol; itu benar secara model dan tidak boleh diganti sembarangan. Kekurangannya ada pada label dan penyajian: nol mudah disalahartikan sebagai biaya disposal nol. Arah perbaikan: tampilkan hasil disposal, bedakan subtotal penjualan dan nilai pokok historis, serta sesuaikan tampilan menurut jenis transaksi.

### A11 — Pemuatan riwayat/dashboard bertumbuh lewat query berulang

Lokasi: `repository/TransactionRepository.java:158`; `TransactionDetailRepository.java:80`; `service/DashboardService.loadDashboard()`.

Pengukuran aktual read-only: membaca **3 transaksi membutuhkan 16 PreparedStatement**. Setiap header memuat ulang produk, admin, detail; tiap detail memuat batch dan produk batch. Cache relasi hanya lokal pada sebagian method. Dashboard membaca semua transaksi beserta detail untuk ringkasan dan tabel “terbaru”; tidak ada LIMIT/paginasi. View kemudian membentuk seluruh baris pada EDT.

Akar: pemetaan objek berulang dan pemuatan penuh digunakan juga untuk kebutuhan ringkasan. Pembacaan sudah berjalan melalui SwingWorker, tetapi materialisasi tabel tetap di EDT. Risiko waktu muat, penggunaan memori, dan freeze saat data besar belum dibenchmark; audit tidak mengklaim freeze terjadi pada dataset kecil saat ini. Arah perbaikan: batasi daftar terbaru, query agregat yang sesuai, serta pemuatan relasi/batch yang lebih efisien tanpa mengubah nominal historis.

### A12 — Tabel kehilangan preferensi dan menyembunyikan kolom penting

Lokasi: `view/DataTable.java:37`, `:40`.

Reproduksi: sesudah pengguna mengurutkan kolom, `setRows()` menghapus sort keys (1 menjadi 0). Method juga mengembalikan seluruh lebar kolom menjadi 145 px. Semua tabel memakai AUTO_RESIZE_OFF. Pada lebar minimum, tabel produk sebelas kolom memerlukan banyak scroll untuk stok/status; tabel kategori dua kolom justru menyisakan area kosong besar. Scroll horizontal berfungsi, jadi kolom bukan hilang permanen.

Akar: `setDataVector()` menandakan perubahan struktur setiap refresh, disertai pengaturan lebar seragam. Arah perbaikan: pembaruan data yang mempertahankan sort/kolom dan konfigurasi lebar menurut isi serta prioritas informasi.

### A13 — Detail riwayat menyembunyikan informasi identitas/waktu

Lokasi: `view/HistoryPanel.java:63`.

Reproduksi render dengan nama produk dan username panjang yang masih dalam batas schema, dialog 650×350: header menjadi elipsis sebelum administrator dan waktu transaksi terlihat. Tidak ada wrap, pemisahan field, atau tooltip header. Bukti: `target/audit-12ra/history-detail-long-name.png`.

Akar: seluruh metadata digabung dalam satu JLabel satu baris. Nominal snapshot tetap ada, tetapi konteks transaksi yang diminta DESIGN.md sulit diperiksa. Arah perbaikan: metadata terpisah yang dapat membungkus dan tetap terbaca pada ukuran minimum.

### A14 — Error pada callback View tidak masuk jalur penanganan error

Lokasi: `view/UiContext.java:74` dan pemanggilan `failure.run()`.

Reproduksi: operasi background sukses; callback penyajian sengaja melempar IllegalStateException. Exception lolos ke uncaught handler EDT, label tetap “Data siap.”, dan error handler menerima nol pesan. Ini simulasi kegagalan View, bukan bukti bahwa semua callback saat ini selalu melempar exception.

Akar: hanya `get()` SwingWorker yang dilindungi try/catch. Status sukses ditulis sebelum callback berhasil; success/failure callback dan pembaruan tampilan tidak dilindungi. Arah perbaikan: tangani kegagalan penyajian secara terpusat dan bedakan dari kegagalan database/hasil commit; jangan menampilkan status siap ketika pembaruan tampilan gagal.

## Cakupan fungsional dan hubungan layer

| Area | Hasil audit dan batas validasi |
|---|---|
| Login/logout | Controller memakai satu AdminSession dari entry point; password tidak diteruskan sebagai hash ke View. Unit autentikasi/sesi dan login GUI fixture lulus. Pemulihan bootstrap gagal bermasalah (A06). Login memakai akun nyata tidak dilakukan. |
| Dashboard | Terhubung ke DashboardService; agregat aktual cocok saat dibaca. Ada risiko stale antarmenu dan pemuatan seluruh riwayat (A04/A07/A11). |
| Kategori | Tambah/edit/hapus terhubung melalui ProductController–CategoryService–CategoryRepository. Foreign key/guard melarang penghapusan kategori dipakai. Dialog fixture diperiksa; CRUD MySQL nyata tidak dilakukan dalam audit ini. |
| Produk | Pencarian literal SQL memakai PreparedStatement dan escape wildcard; filter jenis/kategori/aktif diterapkan di View. Penyimpanan meneruskan subclass sesuai jenis. Ditemukan A01/A04/A09/A12. |
| Batch/inventory | Status dihitung model, bukan kolom baru. Filter produk/status dan pencarian lokal tersedia. Disposal picker memakai hasil filter daftar batch; ketika filter tidak cocok, pilihan disposal dapat kosong walaupun batch lain tersedia. Ini keterikatan UX yang perlu dijelaskan, bukan bukti batch hilang. A04/A08 relevan. |
| Stok masuk | Membuat batch baru dan transaksi IN memakai satu Connection. Validasi tanggal > hari ini, qty/cost positif, dan kode unik per produk ada. Penyimpanan aktual berbeda memang diizinkan. A01/A02/A03/A08 memengaruhi penggunaan. |
| Penjualan | Jalur previewSale → sell terhubung. Controller mengklaim preview sekali, memakai admin sesi, dan membuang preview sesi lama. Service mengunci produk lalu batch, menghitung ulang alokasi/harga dan membandingkan preview. Probe alokasi multi-batch/penolakan kekurangan lulus tanpa DB. A01/A02/A03 tetap berisiko. |
| Disposal | Service hanya mengizinkan expiry <= hari ini atau kondisi simpan tidak cocok, serta memvalidasi saldo. GUI memakai konfirmasi. A01/A02/A03/A04/A10 relevan. |
| Smart Inventory | Formula/prioritas berasal dari model/service. Filter status berlaku pada daftar batch sesuai kontrak, tetapi rincian risiko memakai sumber yang salah cakupan (A05). |
| Riwayat | Filter awal inklusif/akhir eksklusif diterjemahkan dari tanggal akhir GUI inklusif; snapshot uang dipertahankan. Detail terhubung ke findTransaction. A10/A11/A13 relevan. |
| Tombol/navigasi | Seluruh tombol utama mempunyai listener; tidak ditemukan tombol placeholder dari review kode. Bukan berarti seluruh operasi tombol sudah diuji dengan MySQL nyata. MainFrame menggunakan CardLayout; callback refresh dan busy-state memunculkan A07. |
| Exception/EDT | SQL tidak ditemukan di View. Operasi database dijadwalkan SwingWorker; pembaruan komponen ada pada EDT. A14 adalah celah pada penanganan callback, dan A11 risiko beban render EDT. |

## Pemeriksaan aturan bisnis

Probe independen memakai nilai harapan eksplisit dari project.md/DATABASE.md, tidak hanya membandingkan dua method yang menggunakan rumus sama:

- Batas diskon FRESH/PACKAGED pada 15,14,8,7,4,3,1,0,-1 hari cocok. Harga PACKAGED 9999 pada 5 hari menjadi 8499.
- Dataset FS001: A4 T+2, B6 T+10, C3 karantina menghasilkan fisik 13, layak jual 10, risiko 84000. C tidak dihitung dua kali meskipun tanggal dan penyimpanannya sama-sama berisiko.
- Alokasi private pure `InventoryService.allocate()` diperiksa melalui refleksi audit tanpa JDBC: jual 6 menjadi A4+B2, total 76000; permintaan 11 ditolak. Urutan expiry lalu ID juga diperiksa.
- Batch expiry T diblokir; karantina diblokir; setelah pengurangan domain sesuai alokasi, restock menjadi 16. Mengubah harga master tidak mengubah nominal detail yang sudah dirakit.
- Tanggal dan waktu service menggunakan Clock Asia/Jakarta; status HABIS mendahului expiry/karantina sesuai spesifikasi. Stok fisik memasukkan semua saldo, sedangkan stok layak jual mengecualikan expiry/karantina/habis.
- Review transaksi menemukan penggunaan Connection yang sama, product lock sebelum batch lock, serta rollback pada kegagalan sebelum commit. Tidak ditemukan repository stok melakukan commit/rollback/close Connection pemanggil.

**Batas penting:** probe pure tidak menguji commit MySQL atau konkurensi nyata. Audit tidak menjalankan ulang penjualan, disposal, atau simulasi kegagalan insert pada database asli. A03 menunjukkan bahwa atomicity penyimpanan dan pelaporan hasil kepada pengguna adalah dua masalah berbeda.

Perilaku yang tampak mengejutkan tetapi memang diatur dokumen: expiry hari ini dianggap kedaluwarsa; kode batch unik per produk; produk yang pernah mempunyai batch tidak bisa dihapus meskipun saldo nol; penonaktifan memerlukan seluruh saldo fisik nol; restock memakai stok layak jual sehingga dapat muncul ketika stok fisik masih tinggi; harga detail SALE sudah setelah diskon dan tidak boleh didiskon lagi.

## Hasil pengujian yang dijalankan

- JDK 23.0.2. Kompilasi langsung seluruh **60 source main + 21 source test** dengan `--release 23 -encoding UTF-8 -Xlint:all -Werror` lulus tanpa diagnostic.
- Maven offline: `test -Pgui-validation -Dtest=*Test -Dfreshstock.integration=false`, memakai salinan cache yang sudah tersedia di `target/gui-maven-cache`, tanpa unduhan.
- Surefire: **148 tes ditemukan/dilaporkan; 107 lulus, 0 gagal, 0 error, 41 dilewati**. Sebanyak 41 tes integrasi database dilewati berdasarkan property. BUILD SUCCESS tidak menyatakan 148 tes semuanya dijalankan/lulus.
- Probe domain tambahan: **32 cek lulus**; ini executable audit, bukan tambahan 32 tes JUnit.
- Probe negatif UI: parsing spinner, cache setelah failure, cakupan risiko, default storage, reset sorting, pembuangan permintaan worker, sukses tulis diikuti failure refresh, dan callback EDT. Probe sengaja mengamati perilaku cacat; tidak dimasukkan sebagai “tes fitur lulus”.
- Render Swing fixture dilakukan pada desktop Windows, semua menu/tab diuji oleh suite GUI dan diperiksa bersama dialog kategori/produk, bootstrap gagal, serta detail dengan nama panjang. Ini render komponen aplikasi sendiri, bukan rekaman manual seluruh interaksi NetBeans dengan database nyata.
- MySQL 8.4.3, database freshstock_pbo, isolation REPEATABLE-READ. Pembacaan aktual berhasil: admins 1, categories 4, products 1, inventory_batches 2, stock_transactions 3, transaction_details 3. Snapshot SHA-256 isi keenam tabel sebelum/sesudah pembacaan identik. Tidak ada data, akun, atau counter AUTO_INCREMENT yang sengaja diubah.

## Mengapa tes sebelumnya masih hijau

Tes GUI memakai controller memori dan sebelumnya tidak menguji teks mentah spinner; fixture smart juga mengembalikan ringkasan tanpa benar-benar menerapkan parameter filter status. Kasus login bootstrap gagal pada ukuran minimum, kegagalan pembacaan setelah penyimpanan sukses, dan exception callback belum tercakup. Tes JDBC close-after-commit justru mengharapkan exception yang ada; tes tersebut membuktikan lifecycle dan preservasi cause, tetapi belum menguji dampak pesan/ulang transaksi pada GUI.

Dokumentasi juga menyimpan penanda tahap lama: TESTING.md adalah rencana dengan “BELUM DIUJI”, pengantar CONTROLLER_CONTRACT.md masih menyebut belum ada Swing, dan DATABASE.md masih menyebut DDL belum dieksekusi. Dokumen tersebut tidak diperbarui di tahap audit ini. Catatan itu tidak membuktikan fitur belum dibuat; sumber hasil aktual audit ini adalah log dan probe yang tercantum di bawah.

## Bukti dan reproduksi

Laporan ini merupakan satu-satunya file dokumentasi baru. Seluruh harness/log/render audit berada di `target/audit-12ra/`, terpisah dari source aplikasi:

- `AuditProbe.java`, `probe.log`: reproduksi negatif GUI dalam memori.
- `AuditBusinessProbe.java`, `business-probe.log`: 32 cek domain.
- `ReadOnlyAudit.java`, `database-readonly.log`: query read-only, pengukuran query, snapshot enam tabel.
- `AuditUiRender.java`: render dialog dan state login gagal.
- `maven-unit.log`, `compile.log`: hasil Maven dan kompilasi ketat.
- `source-before.csv`: baseline hash source main/test serta file database sebelum harness dijalankan.
- `login-error-minimum.png`, `history-detail-long-name.png`, `product-dialog-minimum.png`, `category-dialog.png`: bukti visual dialog; render halaman/tab dari tes tersimpan di `target/gui-smoke/`.

Harness dapat dikompilasi ulang dengan `javac --release 23 -encoding UTF-8 -Xlint:all -Werror`, classpath berisi `target/classes`, `target/test-classes`, dan JAR lokal pada `target/gui-validation-libs` serta `target/service-validation-libs`. Jalankan main `id.ac.unsil.freshstock.view.AuditProbe`, `AuditBusinessProbe`, `ReadOnlyAudit`, atau `id.ac.unsil.freshstock.view.AuditUiRender` dengan tambahan `target/audit-12ra` pada classpath. Harness render memakai fixture dalam memori; ReadOnlyAudit hanya membaca freshstock_pbo. Artifact target dapat hilang saat Maven clean; laporan tetap tersimpan di docs.

## Urutan perbaikan yang disarankan untuk tahap berikutnya

1. Tangani A01 serta pisahkan hasil commit/penyimpanan dari pembacaan ulang pada A02/A03; tambahkan kasus negatif permanen sebelum mengubah implementasi.
2. Rapikan state error/loading/ready, penjadwalan refresh, dan cakupan risiko (A04/A05/A07/A14).
3. Pulihkan akses login gagal dan perjelas form stok/master/disposal (A06/A08/A09/A10).
4. Perbaiki efisiensi baca, persistensi pengaturan tabel, dan metadata riwayat (A11/A12/A13).
5. Setelah perbaikan, jalankan kasus tulis/konkurensi/rollback end-to-end pada fixture terisolasi sesuai pedoman proyek, dengan snapshot/pembersihan terverifikasi. Jangan menganggap hasil audit read-only sebagai pengganti tahap tersebut.

Tidak ada perbaikan aplikasi yang diterapkan dalam Prompt 12R-A.

---

## Status Pembaruan & Verifikasi Ulang (5 Desember 2026)

Seluruh **14 temuan (`A01`–`A14`)** di atas kini telah ditangani pada tahap perbaikan berikutnya dan diverifikasi ulang:

| ID | Status | Ringkasan Perbaikan |
|---|---|---|
| A01 | Selesai | `UiSupport.quantity(JSpinner)` memvalidasi bilangan bulat penuh dari editor teks dan menolak desimal/huruf/overflow. |
| A02 | Selesai | `StockPanel` menampilkan banner & dialog tanda terima ID/nominal sebelum memanggil `refresh()`. |
| A03 | Selesai | `DataAccessException.isCommitted()` + `JdbcTransaction` menandai kegagalan `close()` setelah `commit()`, dan `ControllerSupport` menyampaikan bahwa transaksi sudah tersimpan agar tidak diulang. |
| A04 | Selesai | `ProductPanel`, `StockPanel`, `DashboardPanel`, `SmartInventoryPanel`, dan `HistoryPanel` membersihkan cache/ringkasan saat gagal muat. |
| A05 | Selesai | `SmartInventoryPanel` menyatukan seluruh batch berisiko sehingga rincian kerugian selalu cocok dengan total `potentialLoss`. |
| A06 | Selesai | `LoginFrame` memakai `JScrollPane` + kartu rata atas sehingga tombol retry dan pesan error terbaca utuh pada `420×500`. |
| A07 | Selesai | `UiContext.scheduleRefresh()` mengantrekan refresh saat sibuk dan `MainFrame` mengunci perpindahan halaman selama transaksi berjalan. |
| A08 | Selesai | `StockPanel` menyelaraskan default penyimpanan masuk ke syarat produk, menampilkan peringatan karantina, dan meminta konfirmasi jika berbeda. |
| A09 | Selesai | `ProductPanel` mengecek riwayat batch saat Edit untuk mengunci field terkunci (`SKU`, `Jenis`, `Syarat`) dan status aktif bila masih ada stok fisik. |
| A10 | Selesai | `StockPanel` menampilkan estimasi/nilai disposal; `HistoryPanel` membedakan kolom non-penjualan (`"—"`) dan detail nilai pokok. |
| A11 | Selesai | `TransactionRepository` & `TransactionDetailRepository` memuat detail/produk/admin secara batch (menghilangkan N+1 query); `DashboardPanel` membatasi tabel riwayat terbaru ke 25 baris. |
| A12 | Selesai | `DataTable` mempertahankan `RowSorter` sort keys dan lebar kolom saat `setRows()`. |
| A13 | Selesai | Dialog detail `HistoryPanel` memakai grid metadata `wrappingText` multi-baris. |
| A14 | Selesai | `UiContext` membungkus callback `success`/`failure` dengan `try/catch` di EDT. |

### Hasil Pengujian Terbaru (5 Desember 2026)
- `mvn -o test -Pgui-validation` (`--release 23 -Xlint:all -Werror`): **38/38 tes View lulus**, 0 gagal/error/dilewati.
- `mvn -o test "-Dfreshstock.integration=true"`: **160/160 tes lulus** (119 unit/GUI + 41 integrasi MySQL `freshstock_pbo`), 0 gagal/error/dilewati.
- Pemeriksaan read-only MySQL (`AuditRerunProbe`): stok fisik `487`, stok layak jual `480`, potensi kerugian `Rp1.010.000`, konsisten di seluruh service dengan snapshot SHA-256 identik sebelum dan sesudah pembacaan.
