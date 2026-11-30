package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Aktifkan dengan -Dfreshstock.integration=true. Semua fixture memakai nama unik.
 * Setiap tes memverifikasi snapshot keenam tabel melalui koneksi baru setelah cleanup.
 */
@EnabledIfSystemProperty(named = "freshstock.integration", matches = "true")
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("freshstock_pbo")
class RepositoryIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private static final LocalDateTime TIME = TODAY.atTime(10, 0);
    private final AdminRepository admins = new AdminRepository();
    private final CategoryRepository categories = new CategoryRepository();
    private final ProductRepository products = new ProductRepository();
    private final BatchRepository batches = new BatchRepository();
    private final TransactionRepository transactions = new TransactionRepository();
    private final TransactionDetailRepository details = new TransactionDetailRepository();
    private Connection connection;
    private Map<String, String> before;

    @BeforeEach
    void openTransactionAndSnapshot() throws Exception {
        connection = ConnectionFactory.open();
        try {
            assertEquals("freshstock_pbo", connection.getCatalog());
            before = RepositoryTestSupport.snapshot(connection);
            connection.setAutoCommit(false);
        } catch (Exception | Error failure) {
            connection.close();
            connection = null;
            throw failure;
        }
    }

    @AfterEach
    void rollbackCloseAndVerifyAllTables() throws Exception {
        if (connection != null) {
            try { connection.rollback(); }
            finally { connection.close(); }
        }
        if (before != null) {
            try (Connection verification = ConnectionFactory.open()) {
                assertTrue(before.equals(RepositoryTestSupport.snapshot(verification)),
                        "Isi keenam tabel harus identik setelah pengujian.");
            }
        }
    }

    @Test
    void adminHashLookupAndCategoryCrud() throws Exception {
        String name = RepositoryTestSupport.uniqueName();
        String hash = RepositoryTestSupport.passwordHash();
        long adminId = admins.insert(connection, new Admin(name, hash));
        Admin loaded = admins.findByUsername(connection, name).orElseThrow();
        assertEquals(adminId, loaded.getId());
        assertEquals(name, admins.findById(connection, adminId).orElseThrow().getUsername());
        assertTrue(hash.equals(loaded.getPasswordHash()), "Hash harus tersimpan utuh.");
        assertTrue(admins.findByUsername(connection, "' OR 1=1 --").isEmpty());
        assertTrue(admins.findById(connection, Long.MAX_VALUE).isEmpty());
        assertSqlFailure(() -> admins.insert(connection, new Admin(name, hash)));

        int initial = categories.findAll(connection).size();
        long categoryId = categories.insert(connection, new Category(name));
        Category category = categories.findById(connection, categoryId).orElseThrow();
        assertEquals(categoryId, categories.findByName(connection, name).orElseThrow().getId());
        assertEquals(initial + 1, categories.findAll(connection).size());
        assertSqlFailure(() -> categories.insert(connection, new Category(name)));
        category.setName(name + "_edit");
        assertTrue(categories.update(connection, category));
        assertEquals(category.getName(), categories.findById(connection, categoryId).orElseThrow().getName());
        assertTrue(categories.deleteUnused(connection, categoryId));
        assertFalse(categories.deleteUnused(connection, categoryId));
        assertTrue(categories.findById(connection, categoryId).isEmpty());
        assertFalse(connection.isClosed());
        assertFalse(connection.getAutoCommit());
    }

    @Test
    void productMappingCrudAndReferencedMasterProtection() throws Exception {
        Fixture fixture = fixture(connection);
        FoodProduct fresh = products.findById(connection, fixture.fresh().getId()).orElseThrow();
        FoodProduct packaged = products.findById(connection, fixture.packaged().getId()).orElseThrow();
        assertInstanceOf(FreshFood.class, fresh);
        assertInstanceOf(PackagedFood.class, packaged);
        assertEquals(fixture.category().getId(), fresh.getCategory().getId());
        assertEquals(fixture.category().getName(), fresh.getCategory().getName());
        assertEquals(25, fresh.discountPercent(5));
        assertEquals(15, packaged.discountPercent(5));
        assertEquals(2, products.search(connection, fixture.category().getName()).size());
        assertTrue(products.search(connection, "' OR 1=1 --").isEmpty());
        assertEquals(fresh.getId(), products.findBySku(connection, fresh.getSku()).orElseThrow().getId());
        assertFalse(categories.deleteUnused(connection, fixture.category().getId()));
        assertFalse(products.deleteUnused(connection, fresh.getId()));
        assertFalse(products.deactivate(connection, fresh.getId()));
        FoodProduct forbidden = new PackagedFood(fresh.getId(), fresh.getSku(), fresh.getName(),
                fresh.getCategory(), fresh.getSellingPrice(), 5, 20, StorageType.ROOM, true);
        assertFalse(products.update(connection, forbidden));
        fresh.setSellingPrice(new BigDecimal("25000"));
        fresh.setName("Nama baru");
        fresh.setStockLimits(2, 30);
        assertTrue(products.update(connection, fresh));
        assertEquals(new BigDecimal("25000"), products.findById(connection, fresh.getId()).orElseThrow().getSellingPrice());
        assertSqlFailure(() -> products.insert(connection, fresh));

        long unusedId = products.insert(connection, new PackagedFood("FREE_" + fixture.admin().getUsername(),
                "Belum dipakai", fixture.category(), BigDecimal.ONE, 0, 1, StorageType.ROOM));
        assertTrue(products.deactivate(connection, unusedId));
        assertFalse(products.findById(connection, unusedId).orElseThrow().isActive());
        assertTrue(products.deleteUnused(connection, unusedId));
        assertTrue(products.findById(connection, unusedId).isEmpty());
    }

    @Test
    void batchMappingFefoStockAndConstraints() throws Exception {
        Fixture fixture = fixture(connection);
        long productId = fixture.fresh().getId();
        InventoryBatch first = batches.findById(connection, fixture.early().getId()).orElseThrow();
        assertEquals(TODAY.plusDays(2), first.getExpiryDate());
        assertEquals(StorageType.CHILLER, first.getActualStorage());
        assertInstanceOf(FreshFood.class, first.getProduct());
        assertEquals(new BigDecimal("12000"), first.getUnitCost());
        assertEquals(3, batches.findByProduct(connection, productId).size());
        assertEquals(13, batches.totalStockByProduct(connection, productId));
        assertEquals(List.of(fixture.early().getId(), fixture.quarantine().getId(), fixture.late().getId()),
                batches.findFefoCandidates(connection, productId).stream().map(InventoryBatch::getId).toList());
        assertEquals(first.getId(), batches.findByCode(connection, productId, "A").orElseThrow().getId());
        assertEquals(BatchStatus.KARANTINA, fixture.quarantine().status(TODAY));
        assertEquals(3, batches.findByProductForUpdate(connection, productId).size());
        assertTrue(batches.findByIdForUpdate(connection, first.getId()).isPresent());
        batches.updateQuantity(connection, first.getId(), 0);
        assertEquals(9, batches.totalStockByProduct(connection, productId));
        assertEquals(2, batches.findAvailableByProduct(connection, productId).size());
        assertThrows(ValidationException.class, () -> batches.updateQuantity(connection, first.getId(), -1));
        assertEquals(0, batches.findById(connection, first.getId()).orElseThrow().getQuantity());
        assertSqlFailure(() -> batches.insert(connection, fixture.early()));
        FoodProduct missing = new FreshFood(Long.MAX_VALUE, "Missing", "Missing", fixture.category(),
                BigDecimal.ONE, 0, 1, StorageType.ROOM, true);
        assertSqlFailure(() -> batches.insert(connection, new InventoryBatch(0, missing, "M", TODAY.plusDays(1),
                StorageType.ROOM, 1, BigDecimal.ONE)));
        try (PreparedStatement statement = connection.prepareStatement("UPDATE inventory_batches SET quantity = -1 WHERE id = ?")) {
            statement.setLong(1, first.getId());
            assertThrows(SQLException.class, statement::executeUpdate);
        }
    }

    @Test
    void saleHistoryPreservesSnapshotsAndDoesNotApplyDiscountTwice() throws Exception {
        Fixture fixture = fixture(connection);
        StockTransaction sale = sale(fixture);
        long id = transactions.insert(connection, sale);
        assertTrue(id > 0);
        StockTransaction history = transactions.findById(connection, id).orElseThrow();
        assertEquals(new BigDecimal("76000"), history.totalSale());
        assertEquals(fixture.admin().getId(), history.getAdmin().getId());
        assertEquals(fixture.fresh().getId(), history.getProduct().getId());
        assertEquals(TIME, history.getCreatedAt());
        assertEquals(2, history.getDetails().size());
        TransactionDetail first = history.getDetails().getFirst();
        assertTrue(first.getId() > 0);
        assertEquals(4, first.getQuantity());
        assertEquals(new BigDecimal("10000"), first.getUnitSalePrice());
        assertEquals(new BigDecimal("12000"), first.getUnitCost());
        assertEquals(50, first.getDiscountPercent());
        assertEquals(new BigDecimal("40000"), first.subtotal());
        assertThrows(UnsupportedOperationException.class, () -> history.getDetails().clear());

        fixture.fresh().setSellingPrice(new BigDecimal("50000"));
        assertTrue(products.update(connection, fixture.fresh()));
        batches.updateQuantity(connection, fixture.early().getId(), 0);
        StockTransaction reloaded = transactions.findById(connection, id).orElseThrow();
        assertEquals(new BigDecimal("76000"), reloaded.totalSale());
        assertEquals(new BigDecimal("10000"), reloaded.getDetails().getFirst().getUnitSalePrice());
        assertEquals(4, reloaded.getDetails().getFirst().getQuantity());
        assertEquals(0, reloaded.getDetails().getFirst().getBatch().getQuantity());
        assertEquals(new BigDecimal("50000"), reloaded.getProduct().getSellingPrice());
        assertTrue(transactions.findById(id).isEmpty(), "Repository tidak boleh commit sendiri.");
    }

    @Test
    void allTransactionTypesAndHistoryFilters() throws Exception {
        Fixture fixture = fixture(connection);
        long saleId = transactions.insert(connection, sale(fixture));
        StockTransaction incoming = new StockTransaction(TransactionType.IN, fixture.fresh(), fixture.admin(), TIME.minusDays(1));
        incoming.addDetail(new TransactionDetail(fixture.early(), 4, new BigDecimal("12000"), BigDecimal.ZERO, 0));
        long incomingId = transactions.insert(connection, incoming);
        StockTransaction disposal = new StockTransaction(TransactionType.DISPOSAL, fixture.fresh(), fixture.admin(), TIME.plusDays(1));
        disposal.addDetail(new TransactionDetail(fixture.quarantine(), 2, new BigDecimal("12000"), BigDecimal.ZERO, 0));
        long disposalId = transactions.insert(connection, disposal);
        assertEquals(BigDecimal.ZERO, transactions.findById(connection, incomingId).orElseThrow().totalSale());
        StockTransaction disposalHistory = transactions.findById(connection, disposalId).orElseThrow();
        assertEquals(BigDecimal.ZERO, disposalHistory.totalSale());
        assertEquals(new BigDecimal("24000"), disposalHistory.getDetails().getFirst().getUnitCost().multiply(BigDecimal.valueOf(2)));
        List<StockTransaction> filtered = transactions.findByFilter(connection, null, fixture.fresh().getId(), null, null);
        assertEquals(List.of(disposalId, saleId, incomingId), filtered.stream().map(StockTransaction::getId).toList());
        assertEquals(List.of(saleId), transactions.findByFilter(connection, TransactionType.SALE, fixture.fresh().getId(),
                TIME, TIME.plusDays(1)).stream().map(StockTransaction::getId).toList());
        assertEquals(2, transactions.findByFilter(connection, null, fixture.fresh().getId(), null, TIME.plusDays(1)).size());
        assertEquals(2, transactions.findByFilter(connection, null, fixture.fresh().getId(), TIME, null).size());
        assertTrue(transactions.findByFilter(connection, TransactionType.IN, fixture.packaged().getId(), null, null).isEmpty());
        assertThrows(ValidationException.class, () -> transactions.findByFilter(connection, null, null, TIME, TIME));
        assertTrue(transactions.findById(connection, Long.MAX_VALUE).isEmpty());
        assertTrue(details.findByTransactionId(Long.MAX_VALUE).isEmpty());
        assertTrue(transactions.findByFilter(null, Long.MAX_VALUE, null, null).isEmpty());
        assertTrue(transactions.findAll(connection).size() >= 3);
        assertNotNull(transactions.findAll());
    }

    @Test
    void detailSingleAndMultipleInsertValidateActualDatabaseRelations() throws Exception {
        Fixture fixture = fixture(connection);
        long id = transactions.insert(connection, sale(fixture));
        TransactionDetail extra = new TransactionDetail(fixture.late(), 1, new BigDecimal("12000"), new BigDecimal("18000"), 10);
        long detailId = details.insert(connection, id, extra);
        List<Long> ids = details.insertAll(connection, id, List.of(extra, extra));
        assertTrue(detailId > 0 && ids.size() == 2 && ids.get(1) > ids.get(0));
        assertEquals(5, details.findByTransactionId(connection, id).size());
        InventoryBatch other = batches.findByProduct(connection, fixture.packaged().getId()).getFirst();
        TransactionDetail wrongProduct = new TransactionDetail(other, 1, BigDecimal.ONE, BigDecimal.ONE, 0);
        assertThrows(ValidationException.class, () -> details.insert(connection, id, wrongProduct));
        // Object mengaku produk header, tetapi batch_id sebenarnya milik produk lain.
        InventoryBatch spoofed = new InventoryBatch(other.getId(), fixture.fresh(), "Spoof", TODAY.plusDays(1), StorageType.CHILLER, 1, BigDecimal.ONE);
        assertThrows(ValidationException.class, () -> details.insert(connection, id,
                new TransactionDetail(spoofed, 1, BigDecimal.ONE, BigDecimal.ONE, 0)));
        StockTransaction incoming = new StockTransaction(TransactionType.IN, fixture.fresh(), fixture.admin(), TIME);
        incoming.addDetail(new TransactionDetail(fixture.early(), 1, BigDecimal.ONE, BigDecimal.ZERO, 0));
        long incomingId = transactions.insert(connection, incoming);
        assertThrows(ValidationException.class, () -> details.insert(connection, incomingId, extra));
        assertThrows(ValidationException.class, () -> details.insertAll(connection, id, null));
        assertThrows(ValidationException.class, () -> details.insert(connection, id, null));
        assertThrows(DataAccessException.class, () -> details.insert(connection, Long.MAX_VALUE, extra));
        assertFalse(connection.isClosed());
        assertFalse(connection.getAutoCommit());
    }

    @Test
    void writeOperationsRejectAutocommitAndHeaderForeignKey() throws Exception {
        Fixture fixture = fixture(connection);
        try (Connection autocommit = ConnectionFactory.open()) {
            assertThrows(ValidationException.class, () -> transactions.insert(autocommit, sale(fixture)));
            assertThrows(ValidationException.class, () -> details.insert(autocommit, 1,
                    new TransactionDetail(fixture.early(), 1, BigDecimal.ONE, BigDecimal.ZERO, 0)));
        }
        StockTransaction invalidAdmin = new StockTransaction(TransactionType.SALE, fixture.fresh(),
                new Admin(Long.MAX_VALUE, "Missing", fixture.admin().getPasswordHash()), TIME);
        invalidAdmin.addDetail(new TransactionDetail(fixture.early(), 1, BigDecimal.ONE, BigDecimal.ONE, 0));
        assertSqlFailure(() -> transactions.insert(connection, invalidAdmin));
        StockTransaction empty = new StockTransaction(TransactionType.IN, fixture.fresh(), fixture.admin(), TIME);
        assertThrows(ValidationException.class, () -> transactions.insert(connection, empty));
        assertThrows(ValidationException.class, () -> transactions.insert(connection, null));
    }

    @Test
    void sqlExceptionsAreWrappedAcrossAllRepositories() throws Exception {
        Connection closed = ConnectionFactory.open();
        closed.close();
        assertSqlFailure(() -> admins.findById(closed, 1));
        assertSqlFailure(() -> categories.findAll(closed));
        assertSqlFailure(() -> products.findAll(closed));
        assertSqlFailure(() -> batches.findAll(closed));
        assertSqlFailure(() -> transactions.findAll(closed));
        assertSqlFailure(() -> details.findByTransactionId(closed, 1));
    }

    @Test
    void jdbcTransactionRollsBackHeaderPartialDetailsAndStockTogether() throws Exception {
        AtomicReference<Connection> used = new AtomicReference<>();
        DataAccessException failure = assertThrows(DataAccessException.class, () -> new JdbcTransaction().execute(c -> {
            used.set(c);
            Fixture fixture = fixtureUnchecked(c);
            batches.updateQuantity(c, fixture.early().getId(), 0);
            StockTransaction sale = sale(fixture);
            InventoryBatch missing = new InventoryBatch(Long.MAX_VALUE, fixture.fresh(), "Missing", TODAY.plusDays(2),
                    StorageType.CHILLER, 1, BigDecimal.ONE);
            sale.addDetail(new TransactionDetail(missing, 1, BigDecimal.ONE, BigDecimal.ONE, 0));
            // Header dan dua detail pertama berhasil, detail ketiga gagal.
            transactions.insert(c, sale);
            fail("Penyimpanan seharusnya gagal.");
            return null;
        }));
        assertEquals("Header transaksi atau batch belum tersimpan.", failure.getMessage());
        assertTrue(used.get().isClosed());
        assertFreshSnapshot();
    }

    @Test
    void jdbcTransactionPreservesSqlAndRuntimeFailuresWithRealRollback() throws Exception {
        SQLException originalSql = new SQLException("Simulasi setelah stok dan riwayat berubah.", "45000");
        DataAccessException failure = assertThrows(DataAccessException.class, () -> new JdbcTransaction().execute(c -> {
            Fixture fixture = fixtureUnchecked(c);
            batches.updateQuantity(c, fixture.early().getId(), 1);
            transactions.insert(c, sale(fixture));
            throw originalSql;
        }));
        assertSame(originalSql, failure.getCause());
        assertFreshSnapshot();
        ValidationException originalRuntime = new ValidationException("Simulasi kegagalan validasi.");
        assertSame(originalRuntime, assertThrows(ValidationException.class, () -> new JdbcTransaction().execute(c -> {
            categories.insert(c, new Category(RepositoryTestSupport.uniqueName()));
            throw originalRuntime;
        })));
        assertFreshSnapshot();
    }

    @Test
    void jdbcTransactionCommitsResultAndCleanupIsVerified() throws Exception {
        String name = RepositoryTestSupport.uniqueName();
        AtomicReference<Connection> used = new AtomicReference<>();
        try {
            long id = new JdbcTransaction().execute(c -> {
                used.set(c);
                return categories.insert(c, new Category(name));
            });
            assertTrue(id > 0);
            assertTrue(used.get().isClosed());
            assertEquals(id, categories.findByName(name).orElseThrow().getId());
        } finally {
            // Hanya hapus fixture bernama unik ini; tidak menyentuh seed/master lainnya.
            new JdbcTransaction().execute(c -> {
                Category category = categories.findByName(c, name).orElse(null);
                if (category != null) {
                    assertTrue(categories.deleteUnused(c, category.getId()));
                }
                return null;
            });
        }
        assertTrue(categories.findByName(name).isEmpty());
        assertFreshSnapshot();
    }

    private void assertFreshSnapshot() throws Exception {
        try (Connection verification = ConnectionFactory.open()) {
            assertTrue(before.equals(RepositoryTestSupport.snapshot(verification)),
                    "Isi keenam tabel harus sama dengan sebelum tes.");
        }
    }

    private static void assertSqlFailure(Runnable action) {
        DataAccessException failure = assertThrows(DataAccessException.class, action::run);
        assertInstanceOf(SQLException.class, failure.getCause());
    }

    private Fixture fixtureUnchecked(Connection c) {
        try { return fixture(c); }
        catch (SQLException exception) { throw new DataAccessException("Gagal membuat fixture JDBC.", exception); }
        catch (RuntimeException exception) { throw exception; }
        catch (Exception exception) { throw new IllegalStateException("Gagal membuat fixture uji.", exception); }
    }

    private Fixture fixture(Connection c) throws Exception {
        String name = RepositoryTestSupport.uniqueName();
        long adminId = admins.insert(c, new Admin(name, RepositoryTestSupport.passwordHash()));
        Admin admin = admins.findById(c, adminId).orElseThrow();
        long categoryId = categories.insert(c, new Category(name));
        Category category = categories.findById(c, categoryId).orElseThrow();
        long freshId = products.insert(c, new FreshFood(name + "F", "Susu", category, new BigDecimal("20000"), 5, 20, StorageType.CHILLER));
        long packagedId = products.insert(c, new PackagedFood(name + "P", "Biskuit", category, new BigDecimal("9999"), 4, 15, StorageType.ROOM));
        FoodProduct fresh = products.findByIdForUpdate(c, freshId).orElseThrow();
        FoodProduct packaged = products.findByIdForUpdate(c, packagedId).orElseThrow();
        InventoryBatch early = insertBatch(c, fresh, "A", 2, StorageType.CHILLER, 4);
        InventoryBatch late = insertBatch(c, fresh, "B", 10, StorageType.CHILLER, 6);
        InventoryBatch quarantine = insertBatch(c, fresh, "C", 2, StorageType.ROOM, 3);
        insertBatch(c, packaged, "A", 5, StorageType.ROOM, 1);
        return new Fixture(admin, category, fresh, packaged, early, late, quarantine);
    }

    private InventoryBatch insertBatch(Connection c, FoodProduct product, String code, int days,
            StorageType storage, int quantity) {
        long id = batches.insert(c, new InventoryBatch(product, code, TODAY.plusDays(days), storage,
                quantity, new BigDecimal("12000"), TODAY));
        return batches.findById(c, id).orElseThrow();
    }

    private StockTransaction sale(Fixture fixture) {
        StockTransaction sale = new StockTransaction(TransactionType.SALE, fixture.fresh(), fixture.admin(), TIME);
        sale.addDetail(new TransactionDetail(fixture.early(), 4, new BigDecimal("12000"), new BigDecimal("10000"), 50));
        sale.addDetail(new TransactionDetail(fixture.late(), 2, new BigDecimal("12000"), new BigDecimal("18000"), 10));
        return sale;
    }

    private record Fixture(Admin admin, Category category, FoodProduct fresh, FoodProduct packaged,
            InventoryBatch early, InventoryBatch late, InventoryBatch quarantine) {
    }
}
