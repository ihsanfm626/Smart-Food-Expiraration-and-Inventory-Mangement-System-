package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.InsufficientStockException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.*;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "freshstock.integration", matches = "true")
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("freshstock_pbo")
class InventoryServiceTest extends ServiceDatabaseTestSupport {

    @Test
    void receivesBatchAndIncomingTransactionAtomically() {
        StockTransaction incoming = receive(fresh, " A ", 2, StorageType.CHILLER, 4);
        assertTrue(incoming.getId() > 0);
        assertEquals(TransactionType.IN, incoming.getType());
        TransactionDetail detail = incoming.getDetails().getFirst();
        assertEquals(4, detail.getQuantity());
        assertEquals(new BigDecimal("12000"), detail.getUnitCost());
        assertEquals(BigDecimal.ZERO, detail.getUnitSalePrice());
        assertEquals(0, detail.getDiscountPercent());
        assertEquals("A", detail.getBatch().getBatchCode());
        assertEquals(TODAY.plusDays(2), detail.getBatch().getExpiryDate());
        assertEquals(4, batchRepository.totalStockByProduct(fresh.getId()));
        assertEquals(1, historyCount());
    }

    @Test
    void mismatchedStorageIsQuarantinedAndCannotBeSold() throws Exception {
        InventoryBatch quarantine = batch(receive(fresh, "Q", 3, StorageType.ROOM, 3));
        assertEquals(BatchStatus.KARANTINA, quarantine.status(TODAY));
        Map<String, String> before = currentSnapshot();
        assertThrows(InsufficientStockException.class, () -> inventory().previewSale(fresh.getId(), 1));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void validatesIncomingDateQuantityCostStorageAndDuplicateCode() throws Exception {
        Map<String, String> before = currentSnapshot();
        for (int qty : new int[]{0, -1}) {
            assertThrows(ValidationException.class, () -> inventory().receiveStock(fresh.getId(), "BAD", TODAY.plusDays(1),
                    StorageType.CHILLER, qty, BigDecimal.ONE, admin.getId()));
        }
        for (java.time.LocalDate expiry : new java.time.LocalDate[]{null, TODAY, TODAY.minusDays(1)}) {
            assertThrows(ValidationException.class, () -> inventory().receiveStock(fresh.getId(), "BAD", expiry,
                    StorageType.CHILLER, 1, BigDecimal.ONE, admin.getId()));
        }
        for (BigDecimal cost : new BigDecimal[]{null, BigDecimal.ZERO, new BigDecimal("-1"), new BigDecimal("1.5")}) {
            assertThrows(ValidationException.class, () -> inventory().receiveStock(fresh.getId(), "BAD", TODAY.plusDays(1),
                    StorageType.CHILLER, 1, cost, admin.getId()));
        }
        assertThrows(ValidationException.class, () -> inventory().receiveStock(fresh.getId(), "BAD", TODAY.plusDays(1),
                null, 1, BigDecimal.ONE, admin.getId()));
        assertThrows(ValidationException.class, () -> receive(fresh, " ", 2, StorageType.CHILLER, 1));
        assertTrue(before.equals(currentSnapshot()));
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        before = currentSnapshot();
        assertThrows(ValidationException.class, () -> receive(fresh, "A", 3, StorageType.CHILLER, 2));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void previewIsReadOnlyAndSaleUsesMultipleFefoBatches() throws Exception {
        InventoryBatch late = batch(receive(fresh, "B", 10, StorageType.CHILLER, 6));
        InventoryBatch early = batch(receive(fresh, "A", 2, StorageType.CHILLER, 4));
        InventoryBatch quarantine = batch(receive(fresh, "Q", 3, StorageType.ROOM, 3));
        Map<String, String> beforePreview = currentSnapshot();
        StockTransaction preview = inventory().previewSale(fresh.getId(), 6);
        assertEquals(0, preview.getId());
        assertNull(preview.getAdmin());
        assertThrows(ValidationException.class, preview::validate);
        assertEquals(List.of(early.getId(), late.getId()), preview.getDetails().stream().map(value -> value.getBatch().getId()).toList());
        assertEquals(List.of(4, 2), preview.getDetails().stream().map(TransactionDetail::getQuantity).toList());
        assertEquals(new BigDecimal("76000"), preview.totalSale());
        assertTrue(beforePreview.equals(currentSnapshot()));
        StockTransaction sale = inventory().sell(fresh.getId(), 6, preview, admin.getId());
        assertEquals(TransactionType.SALE, sale.getType());
        assertEquals(admin.getId(), sale.getAdmin().getId());
        assertEquals(new BigDecimal("76000"), sale.totalSale());
        assertEquals(0, batchRepository.findById(early.getId()).orElseThrow().getQuantity());
        assertEquals(4, batchRepository.findById(late.getId()).orElseThrow().getQuantity());
        assertEquals(3, batchRepository.findById(quarantine.getId()).orElseThrow().getQuantity());
        assertEquals(4, historyCount());
    }

    @Test
    void sameExpiryUsesBatchIdAsTieBreaker() {
        InventoryBatch first = batch(receive(fresh, "A", 3, StorageType.CHILLER, 2));
        InventoryBatch second = batch(receive(fresh, "B", 3, StorageType.CHILLER, 2));
        StockTransaction preview = inventory().previewSale(fresh.getId(), 3);
        assertEquals(List.of(first.getId(), second.getId()), preview.getDetails().stream().map(value -> value.getBatch().getId()).toList());
        assertEquals(List.of(2, 1), preview.getDetails().stream().map(TransactionDetail::getQuantity).toList());
    }

    @Test
    void packagedPolymorphismRoundsHalfUpAndSnapshotsStayUnchanged() {
        receive(packaged, "A", 5, StorageType.ROOM, 2);
        StockTransaction preview = inventory().previewSale(packaged.getId(), 1);
        assertEquals(15, preview.getDetails().getFirst().getDiscountPercent());
        assertEquals(new BigDecimal("8499"), preview.totalSale());
        StockTransaction sale = inventory().sell(packaged.getId(), 1, preview, admin.getId());
        packaged.setSellingPrice(new BigDecimal("20000"));
        new ProductService().update(packaged);
        assertEquals(new BigDecimal("8499"), transactionRepository.findById(sale.getId()).orElseThrow().totalSale());
    }

    @Test
    void insufficientSellableStockNeverChangesAnyTable() throws Exception {
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        receive(fresh, "Q", 2, StorageType.ROOM, 20);
        StockTransaction valid = inventory().previewSale(fresh.getId(), 4);
        Map<String, String> before = currentSnapshot();
        assertThrows(InsufficientStockException.class, () -> inventory().previewSale(fresh.getId(), 5));
        assertThrows(InsufficientStockException.class, () -> inventory().sell(fresh.getId(), 5, valid, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void blocksExpiryOnSameDayAndDisposesExpiredBatch() throws Exception {
        InventoryBatch early = batch(receive(fresh, "A", 1, StorageType.CHILLER, 4));
        StockTransaction oldPreview = inventory().previewSale(fresh.getId(), 1);
        InventoryService tomorrow = new InventoryService(Clock.offset(CLOCK, Duration.ofDays(1)));
        Map<String, String> before = currentSnapshot();
        assertThrows(InsufficientStockException.class, () -> tomorrow.previewSale(fresh.getId(), 1));
        assertThrows(InsufficientStockException.class, () -> tomorrow.sell(fresh.getId(), 1, oldPreview, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
        StockTransaction disposal = tomorrow.dispose(early.getId(), 2, admin.getId());
        assertEquals(TransactionType.DISPOSAL, disposal.getType());
        assertEquals(BigDecimal.ZERO, disposal.totalSale());
        assertEquals(2, batchRepository.findById(early.getId()).orElseThrow().getQuantity());
    }

    @Test
    void disposesQuarantineAtCostWithoutRevenue() {
        InventoryBatch quarantine = batch(receive(fresh, "Q", 3, StorageType.ROOM, 3));
        StockTransaction disposal = inventory().dispose(quarantine.getId(), 2, admin.getId());
        TransactionDetail detail = disposal.getDetails().getFirst();
        assertEquals(TransactionType.DISPOSAL, disposal.getType());
        assertEquals(BigDecimal.ZERO, detail.getUnitSalePrice());
        assertEquals(0, detail.getDiscountPercent());
        assertEquals(new BigDecimal("24000"), detail.getUnitCost().multiply(BigDecimal.valueOf(detail.getQuantity())));
        assertEquals(1, batchRepository.findById(quarantine.getId()).orElseThrow().getQuantity());
    }

    @Test
    void rejectsDisposalOfSellableBatchAndExcessQuantity() throws Exception {
        InventoryBatch normal = batch(receive(fresh, "A", 1, StorageType.CHILLER, 3));
        InventoryBatch quarantine = batch(receive(fresh, "Q", 3, StorageType.ROOM, 3));
        Map<String, String> before = currentSnapshot();
        assertThrows(ValidationException.class, () -> inventory().dispose(normal.getId(), 1, admin.getId()));
        assertThrows(InsufficientStockException.class, () -> inventory().dispose(quarantine.getId(), 4, admin.getId()));
        assertThrows(ValidationException.class, () -> inventory().dispose(quarantine.getId(), 0, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void changedPriceInvalidatesPreviewBeforeAnyWrite() throws Exception {
        receive(fresh, "A", 5, StorageType.CHILLER, 3);
        StockTransaction preview = inventory().previewSale(fresh.getId(), 2);
        fresh.setSellingPrice(new BigDecimal("25000"));
        new ProductService().update(fresh);
        Map<String, String> before = currentSnapshot();
        assertThrows(ValidationException.class, () -> inventory().sell(fresh.getId(), 2, preview, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void anotherSaleInvalidatesOldAllocation() throws Exception {
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        receive(fresh, "B", 10, StorageType.CHILLER, 6);
        StockTransaction stale = inventory().previewSale(fresh.getId(), 6);
        inventory().sell(fresh.getId(), 1, inventory().previewSale(fresh.getId(), 1), admin.getId());
        Map<String, String> before = currentSnapshot();
        assertThrows(ValidationException.class, () -> inventory().sell(fresh.getId(), 6, stale, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void newEarlierBatchInvalidatesOldPreview() throws Exception {
        receive(fresh, "B", 10, StorageType.CHILLER, 6);
        StockTransaction stale = inventory().previewSale(fresh.getId(), 2);
        receive(fresh, "A", 2, StorageType.CHILLER, 4);
        Map<String, String> before = currentSnapshot();
        assertThrows(ValidationException.class, () -> inventory().sell(fresh.getId(), 2, stale, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void inactiveProductAndMissingAdminAreRejected() throws Exception {
        new ProductService().deactivate(fresh.getId());
        assertThrows(ValidationException.class, () -> receive(fresh, "A", 2, StorageType.CHILLER, 1));
        assertThrows(ValidationException.class, () -> inventory().previewSale(fresh.getId(), 1));
        Map<String, String> before = currentSnapshot();
        assertThrows(ValidationException.class, () -> inventory().receiveStock(packaged.getId(), "A", TODAY.plusDays(2),
                StorageType.ROOM, 1, BigDecimal.ONE, Long.MAX_VALUE));
        assertTrue(before.equals(currentSnapshot()));
    }

    @Test
    void rollbackCoversReceiveSaleAndDisposalEvenAfterHistoryInsert() throws Exception {
        InventoryService failing = failingAfterHistoryInsert();
        Map<String, String> before = currentSnapshot();
        assertThrows(DataAccessException.class, () -> failing.receiveStock(fresh.getId(), "FAIL", TODAY.plusDays(2),
                StorageType.CHILLER, 3, new BigDecimal("12000"), admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
        InventoryBatch early = batch(receive(fresh, "A", 2, StorageType.CHILLER, 4));
        InventoryBatch quarantine = batch(receive(fresh, "Q", 3, StorageType.ROOM, 3));
        StockTransaction preview = inventory().previewSale(fresh.getId(), 2);
        before = currentSnapshot();
        assertThrows(DataAccessException.class, () -> failing.sell(fresh.getId(), 2, preview, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
        assertThrows(DataAccessException.class, () -> failing.dispose(quarantine.getId(), 2, admin.getId()));
        assertTrue(before.equals(currentSnapshot()));
        assertEquals(4, batchRepository.findById(early.getId()).orElseThrow().getQuantity());
        assertEquals(3, batchRepository.findById(quarantine.getId()).orElseThrow().getQuantity());
    }

    @Test
    void concurrentSalesCannotOversellStock() throws Exception {
        receive(fresh, "A", 2, StorageType.CHILLER, 10);
        StockTransaction firstPreview = inventory().previewSale(fresh.getId(), 6);
        StockTransaction secondPreview = inventory().previewSale(fresh.getId(), 6);
        var ready = new java.util.concurrent.CountDownLatch(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> first = () -> concurrentSale(firstPreview, ready, start);
            Callable<Boolean> second = () -> concurrentSale(secondPreview, ready, start);
            var a = executor.submit(first);
            var b = executor.submit(second);
            try {
                assertTrue(ready.await(10, TimeUnit.SECONDS));
            } finally { start.countDown(); }
            int successes = (a.get(30, TimeUnit.SECONDS) ? 1 : 0) + (b.get(30, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successes);
        }
        assertEquals(4, batchRepository.totalStockByProduct(fresh.getId()));
        assertEquals(2, historyCount());
    }

    private boolean concurrentSale(StockTransaction preview, java.util.concurrent.CountDownLatch ready,
            java.util.concurrent.CountDownLatch start) throws InterruptedException {
        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        try {
            inventory().sell(fresh.getId(), 6, preview, admin.getId());
            return true;
        } catch (InsufficientStockException exception) {
            return false;
        }
    }

    private InventoryService failingAfterHistoryInsert() {
        TransactionRepository failing = new TransactionRepository() {
            @Override
            public long insert(Connection connection, StockTransaction transaction) {
                super.insert(connection, transaction);
                throw new DataAccessException("Simulasi kegagalan setelah riwayat tersimpan.", new SQLException("Uji rollback."));
            }
        };
        return new InventoryService(new ProductRepository(), new BatchRepository(), failing,
                new AdminRepository(), new JdbcTransaction(), CLOCK);
    }
}
