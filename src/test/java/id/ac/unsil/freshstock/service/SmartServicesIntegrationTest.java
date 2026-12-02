package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import static org.junit.jupiter.api.Assertions.*;

/** Tes baca aktual dengan fixture sementara dan cleanup/snapshot keenam tabel. */
@EnabledIfSystemProperty(named = "freshstock.integration", matches = "true")
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("freshstock_pbo")
class SmartServicesIntegrationTest extends ServiceDatabaseTestSupport {

    @Test void actualSmartAndDashboardDataAreConsistentAndReadOnly() throws Exception {
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        receive(fresh, "B", 10, StorageType.CHILLER, 6);
        receive(fresh, "Q", 3, StorageType.ROOM, 3);
        var before = currentSnapshot();
        SmartInventoryService smart = new SmartInventoryService(CLOCK);
        var view = smart.loadSmartInventory(fresh.getId(), BatchStatus.KARANTINA);
        assertEquals(1, view.batches().size()); assertEquals(BatchStatus.KARANTINA, view.batches().getFirst().status());
        assertEquals(2, view.prioritized().size());
        assertEquals(13, view.physicalStock()); assertEquals(10, view.sellableStock());
        assertEquals(new BigDecimal("84000"), view.potentialLoss());
        assertTrue(view.restock().isEmpty());

        var dashboard = new DashboardService(CLOCK).loadDashboard();
        List<FoodProduct> actualProducts = productRepository.findAll();
        List<InventoryBatch> actualBatches = batchRepository.findAll();
        assertEquals(actualProducts.size(), dashboard.productCount());
        assertEquals(actualProducts.stream().filter(FoodProduct::isActive).count(), dashboard.activeProductCount());
        assertEquals(categoryRepository.findAll().size(), dashboard.categoryCount());
        assertEquals(smart.physicalStock(actualBatches), dashboard.physicalStock());
        assertEquals(smart.sellableStockTotal(actualBatches, TODAY), dashboard.sellableStock());
        assertEquals(smart.potentialLoss(actualBatches, TODAY), dashboard.potentialLoss());
        assertTrue(before.equals(currentSnapshot()), "Service baca tidak boleh mengubah data.");
    }

    @Test void restockAfterSaleUsesSharedFefoAndSellableBalance() {
        receive(fresh, "B", 10, StorageType.CHILLER, 6);
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        receive(fresh, "Q", 3, StorageType.ROOM, 3);
        var preview = inventory().previewSale(fresh.getId(), 6);
        var sale = inventory().sell(fresh.getId(), 6, preview, admin.getId());
        assertEquals(new BigDecimal("76000"), sale.totalSale());
        var view = new SmartInventoryService(CLOCK).loadSmartInventory(fresh.getId(), null);
        assertEquals(7, view.physicalStock()); assertEquals(4, view.sellableStock());
        assertEquals(16, view.restock().getFirst().recommendedQuantity());
        assertEquals(new BigDecimal("36000"), view.potentialLoss());
    }

    @Test void historyFiltersAndSnapshotsUseActualPersistedDetails() throws Exception {
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        receive(fresh, "B", 10, StorageType.CHILLER, 6);
        var sale = inventory().sell(fresh.getId(), 6, inventory().previewSale(fresh.getId(), 6), admin.getId());
        fresh.setSellingPrice(new BigDecimal("50000")); new ProductService().update(fresh);
        var before = currentSnapshot();
        HistoryService history = new HistoryService();
        var values = history.findByFilter(TransactionType.SALE, fresh.getId(), TODAY.atStartOfDay(), TODAY.plusDays(1).atStartOfDay());
        assertEquals(1, values.size()); assertEquals(sale.getId(), values.getFirst().id());
        assertEquals(new BigDecimal("76000"), values.getFirst().totalSale());
        assertEquals(new BigDecimal("10000"), values.getFirst().details().getFirst().unitSalePrice());
        assertEquals(4, values.getFirst().details().getFirst().quantity());
        assertEquals(2, history.findById(sale.getId()).orElseThrow().details().size());
        assertEquals(new BigDecimal("76000"), history.summarize(values).totalSale());
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test void missingProductAndHistoryProduceEmptyResultsWithoutChangingDatabase() throws Exception {
        var before = currentSnapshot();
        var view = new SmartInventoryService(CLOCK).loadSmartInventory(Long.MAX_VALUE, null);
        assertTrue(view.batches().isEmpty()); assertTrue(view.restock().isEmpty());
        assertEquals(0, view.physicalStock()); assertEquals(BigDecimal.ZERO, view.potentialLoss());
        assertTrue(new HistoryService().findById(Long.MAX_VALUE).isEmpty());
        assertTrue(before.equals(currentSnapshot()));
    }
}
