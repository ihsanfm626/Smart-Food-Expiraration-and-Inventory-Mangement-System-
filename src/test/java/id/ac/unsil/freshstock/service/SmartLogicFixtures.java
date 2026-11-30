package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Object untuk tes perhitungan; tidak terhubung ke database. */
final class SmartLogicFixtures {
    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    final Category category = new Category(1, "Makanan");
    final FoodProduct fresh = new FreshFood(1, "FS001", "Susu", category, new BigDecimal("20000"), 5, 20, StorageType.CHILLER, true);
    final FoodProduct packaged = new PackagedFood(2, "FS002", "Biskuit", category, new BigDecimal("9999"), 4, 15, StorageType.ROOM, true);
    final InventoryBatch early = batch(1, fresh, 2, StorageType.CHILLER, 4, 12000);
    final InventoryBatch late = batch(2, fresh, 10, StorageType.CHILLER, 6, 12000);
    final InventoryBatch quarantine = batch(3, fresh, 3, StorageType.ROOM, 3, 12000);

    List<InventoryBatch> batches() { return List.of(late, quarantine, early); }

    static InventoryBatch batch(long id, FoodProduct product, long days, StorageType storage, int quantity, long cost) {
        return new InventoryBatch(id, product, "B" + id, TODAY.plusDays(days), storage, quantity, BigDecimal.valueOf(cost));
    }

    StockTransaction sale() {
        StockTransaction sale = new StockTransaction(1, TransactionType.SALE, fresh,
                new Admin(1, "fixture", "HASH_FOR_MEMORY_TEST_ONLY"), TODAY.atTime(10, 0));
        sale.addDetail(new TransactionDetail(1, early, 4, new BigDecimal("12000"), new BigDecimal("10000"), 50));
        sale.addDetail(new TransactionDetail(2, late, 2, new BigDecimal("12000"), new BigDecimal("18000"), 10));
        return sale;
    }
}
