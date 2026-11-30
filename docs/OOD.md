# OOD — Object-Oriented Design

## 3.1 Arsitektur dan struktur package
Root package: `id.ac.unsil.freshstock`. Satu proyek Maven, bukan multi-module.
```text
src/main/java/id/ac/unsil/freshstock/
  FreshStock.java
  config/DatabaseConnection.java
  model/ (Admin, Category, FoodProduct, FreshFood, PackagedFood,
          InventoryBatch, StockTransaction, TransactionDetail, enums)
  repository/ (AdminRepository, CategoryRepository, ProductRepository,
               BatchRepository, TransactionRepository)
  service/ (AuthService, InventoryService, SmartInventoryService)
  controller/ (AuthController, ProductController, InventoryController)
  view/ (LoginFrame, MainFrame, DashboardPanel, ProductPanel, CategoryPanel,
         StockPanel, SmartInventoryPanel, HistoryPanel)
  exception/ (ValidationException, InsufficientStockException)
```
`FreshStock` merakit dependency dan membuka Swing EDT. Model memuat aturan lokal, service menangani alur bisnis/transaction boundary, repository mengakses JDBC, controller menghubungkan view dengan service/repository untuk master data. View tidak menulis SQL. Gunakan `SwingWorker` untuk operasi DB yang berpotensi memblokir UI.

## 3.2 Kontrak tipe
Enum: `FoodType { FRESH, PACKAGED }`, `StorageType { ROOM, CHILLER, FREEZER }`, `TransactionType { IN, SALE, DISPOSAL }`, `BatchStatus { HABIS, KEDALUWARSA, KARANTINA, PRIORITAS, MENDEKATI, PERHATIAN, AMAN }`. ID `long` (0 jika belum tersimpan); jumlah `int`; harga `BigDecimal` (rupiah utuh); tanggal `LocalDate`; timestamp `LocalDateTime`. Semua atribut private; constructor dan getter public; setter hanya untuk atribut master yang boleh berubah, saldo diubah via method tervalidasi.

## 3.3 Design Class Diagram
```plantuml
@startuml
skinparam classAttributeIconSize 0
class Admin {
 - id: long
 - username: String
 - passwordHash: String
 + getId(): long
 + getUsername(): String
}
class Category {
 - id: long
 - name: String
 + getName(): String
 + setName(name: String): void
}
abstract class FoodProduct {
 - id: long
 - sku: String
 - name: String
 - category: Category
 - sellingPrice: BigDecimal
 - minStock: int
 - targetStock: int
 - requiredStorage: StorageType
 - active: boolean
 + discountPercent(days: long): int {abstract}
 + getType(): FoodType {abstract}
 + discountedPrice(days: long): BigDecimal
 + getSellingPrice(): BigDecimal
 + getRequiredStorage(): StorageType
}
class FreshFood {
 + discountPercent(days: long): int
 + getType(): FoodType
}
class PackagedFood {
 + discountPercent(days: long): int
 + getType(): FoodType
}
class InventoryBatch {
 - id: long
 - product: FoodProduct
 - batchCode: String
 - expiryDate: LocalDate
 - actualStorage: StorageType
 - quantity: int
 - unitCost: BigDecimal
 + daysRemaining(today: LocalDate): long
 + isSellable(today: LocalDate): boolean
 + status(today: LocalDate): BatchStatus
 + decrease(qty: int): void
}
class StockTransaction {
 - id: long
 - type: TransactionType
 - product: FoodProduct
 - admin: Admin
 - createdAt: LocalDateTime
 - details: List<TransactionDetail>
 + addDetail(detail: TransactionDetail): void
 + totalSale(): BigDecimal
}
class TransactionDetail {
 - id: long
 - batch: InventoryBatch
 - quantity: int
 - unitCost: BigDecimal
 - unitSalePrice: BigDecimal
 - discountPercent: int
 + subtotal(): BigDecimal
}
class InventoryService {
 + receiveStock(productId: long, batchCode: String, expiryDate: LocalDate, actualStorage: StorageType, qty: int, unitCost: BigDecimal, adminId: long): StockTransaction
 + previewSale(productId: long, qty: int): StockTransaction
 + sell(productId: long, qty: int, expectedPreview: StockTransaction, adminId: long): StockTransaction
 + dispose(batchId: long, qty: int, adminId: long): StockTransaction
}
class SmartInventoryService {
 + prioritize(batches: List<InventoryBatch>, today: LocalDate): List<InventoryBatch>
 + sellableStock(batches: List<InventoryBatch>, today: LocalDate): int
 + recommendedRestock(product: FoodProduct, batches: List<InventoryBatch>, today: LocalDate): int
 + potentialLoss(batches: List<InventoryBatch>, today: LocalDate): BigDecimal
}
class BatchRepository
class TransactionRepository
class ProductRepository
Category "1" -- "0..*" FoodProduct
FoodProduct <|-- FreshFood
FoodProduct <|-- PackagedFood
FoodProduct "1" -- "0..*" InventoryBatch
Admin "1" -- "0..*" StockTransaction
FoodProduct "1" -- "0..*" StockTransaction
StockTransaction "1" *-- "1..*" TransactionDetail
InventoryBatch "1" -- "0..*" TransactionDetail
InventoryService ..> BatchRepository
InventoryService ..> ProductRepository
InventoryService ..> TransactionRepository
InventoryService ..> SmartInventoryService
SmartInventoryService ..> InventoryBatch
@enduml
```
Diagram memuat kelas inti; getter/constructor rutin dan kelas GUI tidak seluruhnya ditampilkan agar terbaca. Kelas yang dipakai di kode harus diselaraskan saat finalisasi.

## 3.4 Penerapan PBO
- Abstraction: `abstract FoodProduct` mendefinisikan `discountPercent` dan `getType`.
- Inheritance: `FreshFood extends FoodProduct`, `PackagedFood extends FoodProduct`.
- Polymorphism: `List<FoodProduct>` berisi kedua tipe; pemanggilan `product.discountPercent(days)` menjalankan override masing-masing. Repository memetakan kolom type ke subclass.
- Encapsulation: field private, constructor validasi, `InventoryBatch.decrease` menolak qty <=0 atau > saldo. Getter koleksi detail mengembalikan salinan/unmodifiable list.
- Association: Category–FoodProduct, FoodProduct–Batch; Composition: StockTransaction memiliki TransactionDetail.
- Collection: `List`, `ArrayList`, `Comparator` urut expiry lalu id. Exception: `ValidationException` dan `InsufficientStockException`, SQL exception ditangani service, pesan aman di view.

## 3.5 Kontrak integrasi repository
`DatabaseConnection.open(): Connection`; connection baru per operasi service. Repository master boleh memakai koneksi sendiri untuk baca sederhana, tetapi transaksi stok harus memakai koneksi yang dikirim service.
- `ProductRepository.findById(Connection c,long id): Optional<FoodProduct>`; `findAll(Connection c): List<FoodProduct>`; `insert`, `update`, `deleteUnused` untuk CRUD. `findByIdForUpdate(Connection c,long id)` mengunci produk untuk operasi stok.
- `BatchRepository.findByProduct(Connection c,long productId): List<InventoryBatch>`; `findByProductForUpdate(Connection c,long productId)` dengan `FOR UPDATE`; `findById(Connection c,long id): Optional<InventoryBatch>`; `insert(Connection c,InventoryBatch batch): long`; `updateQuantity(Connection c,long batchId,int qty): void`.
- `TransactionRepository.insert(Connection c,StockTransaction transaction): long` menyimpan header dan detail; `findAll(Connection c): List<StockTransaction>` memuat riwayat beserta detail.
- `CategoryRepository` CRUD; `AdminRepository.findByUsername(Connection c,String username): Optional<Admin>` dan insert akun awal.
- `AuthService.login(String username,String password): Optional<Admin>`. Admin ID sesi dipakai pada transaksi. Tidak menyimpan password di log.

`InventoryService` menerima `Clock` (produksi Asia/Jakarta) agar tanggal dapat diuji. Preview tidak menulis DB. Saat sell, hitung kembali alokasi, bandingkan batch/qty/diskon/harga dengan expectedPreview; jika berbeda tolak dan minta preview baru. Detail SALE menyimpan harga setelah diskon; detail IN/DISPOSAL memakai unitSalePrice=0 dan discountPercent=0. `potentialLoss` memakai semua batch tersisa, termasuk produk nonaktif bila ada; `recommendedRestock` mengembalikan 0 jika produk nonaktif. Semua list argumen restock adalah batch produk bersangkutan.

## 3.6 Sequence Diagram 1 — Stok Masuk
```plantuml
@startuml
actor Admin
boundary StockPanel
control InventoryController
control InventoryService
participant ProductRepository
participant BatchRepository
participant TransactionRepository
database MySQL
Admin -> StockPanel : isi form dan simpan
StockPanel -> InventoryController : receiveStock(form)
InventoryController -> InventoryService : receiveStock(...)
InventoryService -> MySQL : BEGIN
InventoryService -> ProductRepository : findByIdForUpdate(c,id)
ProductRepository -> MySQL : SELECT FOR UPDATE
InventoryService -> InventoryService : validasi BR01–BR04
alt data valid dan operasi DB berhasil
 InventoryService -> BatchRepository : insert(c,batch)
 BatchRepository -> MySQL : INSERT batch
 InventoryService -> TransactionRepository : insert(c,transaction)
 TransactionRepository -> MySQL : INSERT header + detail
 InventoryService -> MySQL : COMMIT
 InventoryService --> InventoryController : StockTransaction
 InventoryController --> StockPanel : refresh + sukses
else validasi/DB gagal
 InventoryService -> MySQL : ROLLBACK
 InventoryService --> InventoryController : exception
 InventoryController --> StockPanel : pesan gagal
end
@enduml
```

## 3.7 Sequence Diagram 2 — Penjualan FEFO
```plantuml
@startuml
actor Admin
boundary StockPanel
control InventoryController
control InventoryService
participant ProductRepository
participant BatchRepository
participant SmartInventoryService
participant TransactionRepository
database MySQL
Admin -> StockPanel : pilih produk dan qty
StockPanel -> InventoryController : previewSale(id,qty)
InventoryController -> InventoryService : previewSale(id,qty)
InventoryService -> ProductRepository : findById(c,id)
InventoryService -> BatchRepository : findByProduct(c,id)
InventoryService -> SmartInventoryService : prioritize(batches,today)
InventoryService -> InventoryService : alokasi + diskon
InventoryService --> InventoryController : preview
InventoryController --> StockPanel : tampilkan preview
Admin -> StockPanel : konfirmasi
StockPanel -> InventoryController : sell(...,preview)
InventoryController -> InventoryService : sell(...,preview,adminId)
InventoryService -> MySQL : BEGIN
InventoryService -> ProductRepository : findByIdForUpdate(c,id)
InventoryService -> BatchRepository : findByProductForUpdate(c,id)
InventoryService -> SmartInventoryService : prioritize(batches,today)
InventoryService -> InventoryService : validasi ulang + cocokkan preview
alt stok cukup, preview cocok, DB berhasil
 loop setiap batch teralokasi
 InventoryService -> BatchRepository : updateQuantity(c,id,qty)
 end
 InventoryService -> TransactionRepository : insert(c,transaction)
 InventoryService -> MySQL : COMMIT
 InventoryService --> InventoryController : transaksi
 InventoryController --> StockPanel : refresh + sukses
else stok kurang/berubah/DB gagal
 InventoryService -> MySQL : ROLLBACK
 InventoryService --> InventoryController : exception
 InventoryController --> StockPanel : pesan gagal / preview ulang
end
@enduml
```

## 3.8 Sequence Diagram 3 — Restock dan Potensi Kerugian
```plantuml
@startuml
actor Admin
boundary SmartInventoryPanel
control InventoryController
participant ProductRepository
participant BatchRepository
participant SmartInventoryService
Admin -> SmartInventoryPanel : buka rekomendasi
SmartInventoryPanel -> InventoryController : loadSmartInventory()
InventoryController -> ProductRepository : findAll(c)
loop setiap produk
 InventoryController -> BatchRepository : findByProduct(c,id)
 InventoryController -> SmartInventoryService : recommendedRestock(product,batches,today)
 InventoryController -> SmartInventoryService : potentialLoss(batches,today)
 InventoryController -> SmartInventoryService : prioritize(batches,today)
end
InventoryController --> SmartInventoryPanel : ringkasan dan daftar
@enduml
```

## 3.9 Activity Diagram 1 — Stok Masuk
```plantuml
@startuml
start
:Admin pilih produk dan isi form batch;
:Validasi kode, tanggal, jumlah, harga;
if (Data valid?) then (Ya)
 :Tentukan status simpan;
 :Mulai transaksi database;
 :Simpan batch dan transaksi IN;
 if (Berhasil?) then (Ya)
  :Commit dan refresh stok;
 else (Tidak)
  :Rollback dan tampilkan pesan gagal;
 endif
else (Tidak)
 :Tampilkan pesan validasi;
endif
stop
@enduml
```

## 3.10 Activity Diagram 2 — Penjualan FEFO
```plantuml
@startuml
start
:Pilih produk dan jumlah;
:Ambil batch layak jual dan urut FEFO;
if (Stok cukup?) then (Ya)
 :Hitung alokasi dan diskon per batch;
 :Tampilkan preview;
 if (Admin konfirmasi?) then (Ya)
  :Mulai transaksi dan kunci data;
  :Validasi ulang dan bandingkan preview;
  if (Valid dan penyimpanan DB berhasil?) then (Ya)
   :Kurangi stok dan catat transaksi atomik;
   :Commit dan tampilkan hasil;
  else (Tidak)
   :Rollback dan minta preview ulang / tampilkan error;
  endif
 else (Tidak)
  :Batalkan tanpa perubahan;
 endif
else (Tidak)
 :Tolak penjualan;
endif
stop
@enduml
```

## 3.11 Rancangan UI dan penyimpanan
Lihat DESIGN.md dan DATABASE.md. Diagram PlantUML berupa source rancangan, belum dirender/diuji sintaks oleh aplikasi PlantUML. Setelah kode final, perbarui diagram jika terjadi perubahan yang disetujui.
