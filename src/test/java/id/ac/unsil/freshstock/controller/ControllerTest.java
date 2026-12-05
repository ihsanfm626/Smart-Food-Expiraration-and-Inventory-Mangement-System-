package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.*;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static id.ac.unsil.freshstock.controller.ControllerResult.Code.*;
import static org.junit.jupiter.api.Assertions.*;

class ControllerTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private final AdminSession session = new AdminSession();
    private final String secret = UUID.randomUUID().toString();
    private final Admin admin = new Admin(42, "admin", "MEMORY_ONLY_HASH");
    private final Category category = new Category(1, "Food");
    private final FoodProduct product = new FreshFood(1, "F1", "Susu", category, new BigDecimal("20000"), 5, 20, StorageType.CHILLER, true);
    private final InventoryBatch batch = new InventoryBatch(1, product, "A", TODAY.plusDays(2), StorageType.CHILLER, 10, new BigDecimal("12000"));
    private final FakeAuth auth = new FakeAuth();
    private final AuthController authentication = new AuthController(auth, session);
    private final FakeCategory categories = new FakeCategory();
    private final FakeProduct products = new FakeProduct();
    private final ProductController master = new ProductController(session, categories, products);
    private final FakeInventory inventory = new FakeInventory();
    private final HistoryService history = new HistoryService() {
        @Override public List<TransactionView> findByFilter(TransactionType type, Long productId, LocalDateTime from, LocalDateTime to) {
            return List.of(describe(transaction(TransactionType.SALE, 2, 42)));
        }
        @Override public Optional<TransactionView> findById(long id) {
            return id == 1 ? Optional.of(describe(transaction(TransactionType.SALE, 2, 42))) : Optional.empty();
        }
    };
    private final SmartInventoryService smart = new SmartInventoryService() {
        @Override public SmartView loadSmartInventory(Long productId, BatchStatus status) {
            return summarize(List.of(product), List.of(batch), TODAY);
        }
    };
    private final DashboardService dashboard = new DashboardService() {
        @Override public DashboardView loadDashboard() {
            return summarize(List.of(product), List.of(category), List.of(batch), List.of(), TODAY);
        }
    };
    private final InventoryController stock = new InventoryController(session, inventory, smart, dashboard, history);

    @Test void rejectsAllProtectedOperationsBeforeLogin() {
        assertEquals(AUTH_REQUIRED, master.loadProducts().code());
        assertEquals(AUTH_REQUIRED, master.createCategory("Food").code());
        assertEquals(AUTH_REQUIRED, stock.loadDashboard().code());
        assertEquals(AUTH_REQUIRED, stock.loadSmartInventory(null, null).code());
        assertEquals(AUTH_REQUIRED, stock.loadHistory(null, null, null, null).code());
        assertEquals(AUTH_REQUIRED, stock.previewSale(1, 1).code());
        assertEquals(AUTH_REQUIRED, stock.sell(1, 1).code());
        assertEquals(0, products.calls); assertEquals(0, inventory.sellCalls);
    }

    @Test void successfulLoginExposesIdentityWithoutPasswordHash() {
        var result = authentication.login("admin", secret);
        assertTrue(result.success()); assertEquals(42, result.data().id());
        assertFalse(result.toString().contains("MEMORY_ONLY_HASH"));
        assertTrue(authentication.currentAdmin().isPresent());
        assertTrue(master.loadProducts().success());
    }

    @Test void failedLoginAndLogoutClearPriorSession() {
        login();
        assertEquals(AUTH_FAILED, authentication.login("unknown", secret).code());
        assertTrue(authentication.currentAdmin().isEmpty());
        login();
        assertEquals(AUTH_FAILED, authentication.login("admin", "wrong").code());
        login(); assertTrue(authentication.logout().success());
        assertEquals(AUTH_REQUIRED, master.loadCategories().code());
    }

    @Test void emptyLoginInputIsRejectedAndDoesNotCallAuthService() {
        assertEquals(VALIDATION_ERROR, authentication.login(" ", secret).code());
        assertEquals(VALIDATION_ERROR, authentication.login("admin", " ").code());
        assertEquals(0, auth.calls); assertTrue(session.currentAdmin().isEmpty());
    }

    @Test void databaseLoginFailureClearsSessionAndUsesSafeMessage() {
        login(); auth.failure = new DataAccessException("Sensitive database details");
        var result = authentication.login("admin", secret);
        assertEquals(DATA_ERROR, result.code()); assertNull(result.data());
        assertFalse(result.message().contains("Sensitive")); assertTrue(session.currentAdmin().isEmpty());
    }

    @Test void loginCompletingAfterLogoutCannotRestoreSession() {
        auth.onLogin = session::logout;
        assertEquals(AUTH_REQUIRED, authentication.login("admin", secret).code());
        assertTrue(session.currentAdmin().isEmpty());
    }

    @Test void lateLoginCannotReplaceNewerLogin() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        auth.onLogin = () -> {
            if (attempts.incrementAndGet() == 1) {
                entered.countDown();
                await(release);
            }
        };
        try (var executor = Executors.newSingleThreadExecutor()) {
            var old = executor.submit(() -> authentication.login("admin", secret));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                assertTrue(authentication.login("admin", secret).success());
            } finally { release.countDown(); }
            assertEquals(AUTH_REQUIRED, old.get(5, TimeUnit.SECONDS).code());
        }
        assertEquals(42, session.currentAdmin().orElseThrow().id());
    }

    @Test void validatesControllerIdsAndNullProducts() {
        login();
        assertEquals(VALIDATION_ERROR, master.findProduct(0).code());
        assertEquals(VALIDATION_ERROR, master.createProduct(null).code());
        assertEquals(VALIDATION_ERROR, master.updateCategory(0, "A").code());
        assertEquals(VALIDATION_ERROR, stock.previewSale(0, 1).code());
        assertEquals(VALIDATION_ERROR, stock.findTransaction(0).code());
        assertEquals(0, inventory.previewCalls);
    }

    @Test void delegatesCategoryAndProductManagementToServices() {
        login();
        assertTrue(master.createCategory("A").success());
        assertTrue(master.updateCategory(1, "B").success());
        assertTrue(master.deleteCategory(1).success());
        assertTrue(master.createProduct(product).success());
        assertTrue(master.updateProduct(product).success());
        assertTrue(master.findProduct(1).data().isPresent());
        assertTrue(master.searchProducts("Susu").success());
        assertTrue(master.deactivateProduct(1).success());
        assertTrue(master.deleteProduct(1).success());
        assertTrue(products.calls >= 6); assertEquals(3, categories.writes);
        assertThrows(UnsupportedOperationException.class, () -> master.loadProducts().data().clear());
    }

    @Test void handlesDatabaseAndUnexpectedErrorsWithoutLeakingDetails() {
        login(); products.failure = new DataAccessException("Sensitive SQL");
        var database = master.loadProducts();
        assertEquals(DATA_ERROR, database.code()); assertNull(database.data());
        assertFalse(database.message().contains("Sensitive"));
        products.failure = new IllegalStateException("Internal details");
        assertEquals(OPERATION_FAILED, master.loadProducts().code());
        products.failure = new ValidationException((String) null);
        assertEquals(VALIDATION_ERROR, master.loadProducts().code());
    }

    @Test void doesNotExposeResultWhenLogoutOccursDuringOperation() {
        login(); products.onLoad = session::logout;
        var result = master.loadProducts();
        assertEquals(AUTH_REQUIRED, result.code()); assertNull(result.data());
    }

    @Test void sameAdminReloginStillInvalidatesOldOperationGeneration() {
        login(); products.onLoad = () -> { session.logout(); login(); };
        assertEquals(AUTH_REQUIRED, master.loadProducts().code());
        assertTrue(session.currentAdmin().isPresent());
    }

    @Test void preparesDashboardSmartBatchAndHistoryResults() {
        login();
        assertEquals(10, stock.loadDashboard().data().physicalStock());
        assertEquals(1, stock.loadBatches(null, null).data().size());
        assertEquals(10, stock.loadSmartInventory(null, null).data().sellableStock());
        assertEquals(new BigDecimal("20000"), stock.loadHistory(null, null, null, null).data().summary().totalSale());
        assertEquals(1, stock.findTransaction(1).data().orElseThrow().details().size());
    }

    @Test void stockWritesAlwaysUseSessionAdminAndReturnSafeDtos() {
        login();
        var incoming = stock.receiveStock(1, "A", TODAY.plusDays(2), StorageType.CHILLER, 2, BigDecimal.ONE);
        assertTrue(incoming.success()); assertEquals(42, inventory.lastAdminId);
        assertFalse(incoming.toString().contains("MEMORY_ONLY_HASH"));
        assertTrue(stock.dispose(1, 1).success()); assertEquals(42, inventory.lastAdminId);
    }

    @Test void confirmationRequiresPreviewAndConsumesItOnce() {
        login();
        assertEquals(VALIDATION_ERROR, stock.sell(1, 2).code());
        var preview = stock.previewSale(1, 2);
        assertTrue(preview.success()); assertEquals(new BigDecimal("20000"), preview.data().totalSale());
        assertThrows(UnsupportedOperationException.class, () -> preview.data().details().clear());
        assertTrue(stock.sell(1, 2).success()); assertEquals(42, inventory.lastAdminId);
        assertEquals(VALIDATION_ERROR, stock.sell(1, 2).code()); assertEquals(1, inventory.sellCalls);
    }

    @Test void mismatchedPreviewAndChangedSessionAreRejected() {
        login(); stock.previewSale(1, 2);
        assertEquals(VALIDATION_ERROR, stock.sell(1, 3).code());
        stock.previewSale(1, 2); authentication.logout(); login();
        assertEquals(VALIDATION_ERROR, stock.sell(1, 2).code()); assertEquals(0, inventory.sellCalls);
    }

    @Test void failedSaleRequiresNewPreviewAndIsNotReportedAsSuccess() {
        login(); stock.previewSale(1, 2);
        inventory.saleFailure = new InsufficientStockException("Stok berubah.");
        var result = stock.sell(1, 2);
        assertEquals(VALIDATION_ERROR, result.code()); assertNull(result.data());
        inventory.saleFailure = null;
        assertEquals(VALIDATION_ERROR, stock.sell(1, 2).code()); assertEquals(1, inventory.sellCalls);
    }

    @Test void latePreviewCannotOverwriteNewerPreview() throws Exception {
        login();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        inventory.onPreview = () -> { if (calls.incrementAndGet() == 1) { entered.countDown(); await(release); } };
        try (var executor = Executors.newSingleThreadExecutor()) {
            var old = executor.submit(() -> stock.previewSale(1, 1));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                assertTrue(stock.previewSale(1, 2).success());
            } finally { release.countDown(); }
            assertEquals(VALIDATION_ERROR, old.get(5, TimeUnit.SECONDS).code());
        }
        assertTrue(stock.sell(1, 2).success());
    }

    @Test void resultRejectsInconsistentErrorPayload() {
        assertThrows(IllegalArgumentException.class,
                () -> new ControllerResult<>(false, "data", DATA_ERROR, "Error"));
    }

    @Test void setupFirstAdminAuthenticatesSessionAndValidatesInput() {
        assertEquals(VALIDATION_ERROR, authentication.setupFirstAdmin(" ", secret).code());
        assertEquals(VALIDATION_ERROR, authentication.setupFirstAdmin("admin", " ").code());
        var created = authentication.setupFirstAdmin("pengelola", secret);
        assertTrue(created.success());
        assertEquals("pengelola", created.data().username());
        assertEquals("pengelola", authentication.currentAdmin().orElseThrow().username());
        auth.setupFailure = new ValidationException("Akun administrator sudah tersedia.");
        assertEquals(VALIDATION_ERROR, authentication.setupFirstAdmin("lain", secret).code());
    }

    @Test void postCommitCloseFailureUsesDistinctMessageWithoutSuggestingRetry() {
        login();
        inventory.saleFailure = new DataAccessException("Close gagal", new java.sql.SQLException("close"), true);
        assertTrue(stock.previewSale(1, 1).success());
        var result = stock.sell(1, 1);
        assertEquals(DATA_ERROR, result.code());
        assertTrue(result.message().contains("sudah tersimpan"));
        assertFalse(result.message().contains("coba kembali"));
    }

    private void login() { assertTrue(authentication.login("admin", secret).success()); }

    private static void await(CountDownLatch latch) {
        try { assertTrue(latch.await(5, TimeUnit.SECONDS)); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new AssertionError(exception); }
    }

    private StockTransaction transaction(TransactionType type, int quantity, long adminId) {
        StockTransaction transaction = new StockTransaction(1, type, product,
                new Admin(adminId, "admin", "MEMORY_ONLY_HASH"), TODAY.atTime(10, 0));
        transaction.addDetail(new TransactionDetail(batch, quantity, batch.getUnitCost(),
                type == TransactionType.SALE ? new BigDecimal("10000") : BigDecimal.ZERO, type == TransactionType.SALE ? 50 : 0));
        return transaction;
    }

    private final class FakeAuth extends AuthService {
        private int calls; private RuntimeException failure; private RuntimeException setupFailure; private Runnable onLogin = () -> { };
        @Override public Optional<Admin> login(String username, String password) {
            calls++; onLogin.run(); if (failure != null) { throw failure; }
            return "admin".equals(username) && secret.equals(password) ? Optional.of(admin) : Optional.empty();
        }
        @Override public Admin setupFirstAdmin(String username, String password) {
            if (setupFailure != null) { throw setupFailure; }
            return new Admin(42, username.strip(), "MEMORY_ONLY_HASH");
        }
    }

    private final class FakeCategory extends CategoryService {
        private int writes;
        @Override public List<Category> findAll() { return List.of(category); }
        @Override public Category create(String name) { writes++; return new Category(2, name); }
        @Override public Category update(long id, String name) { writes++; return new Category(id, name); }
        @Override public void delete(long id) { writes++; }
    }

    private final class FakeProduct extends ProductService {
        private int calls; private RuntimeException failure; private Runnable onLoad = () -> { };
        @Override public List<FoodProduct> findAll() {
            calls++; onLoad.run(); if (failure != null) { throw failure; } return List.of(product);
        }
        @Override public Optional<FoodProduct> findById(long id) { calls++; return Optional.of(product); }
        @Override public FoodProduct create(FoodProduct value) { calls++; return value; }
        @Override public FoodProduct update(FoodProduct value) { calls++; return value; }
        @Override public List<FoodProduct> search(String keyword) { calls++; return List.of(product); }
        @Override public void deactivate(long id) { calls++; }
        @Override public void delete(long id) { calls++; }
    }

    private final class FakeInventory extends InventoryService {
        private int previewCalls; private int sellCalls; private long lastAdminId;
        private RuntimeException saleFailure; private Runnable onPreview = () -> { };
        @Override public StockTransaction previewSale(long productId, int qty) {
            previewCalls++; onPreview.run();
            StockTransaction preview = StockTransaction.preview(product, TODAY.atTime(10, 0));
            preview.addDetail(new TransactionDetail(batch, qty, batch.getUnitCost(), new BigDecimal("10000"), 50));
            return preview;
        }
        @Override public StockTransaction sell(long id, int qty, StockTransaction preview, long adminId) {
            sellCalls++; lastAdminId = adminId; if (saleFailure != null) { throw saleFailure; }
            return transaction(TransactionType.SALE, qty, adminId);
        }
        @Override public StockTransaction receiveStock(long id, String code, LocalDate date, StorageType storage,
                int qty, BigDecimal cost, long adminId) { lastAdminId = adminId; return transaction(TransactionType.IN, qty, adminId); }
        @Override public StockTransaction dispose(long id, int qty, long adminId) {
            lastAdminId = adminId; return transaction(TransactionType.DISPOSAL, qty, adminId);
        }
    }
}
