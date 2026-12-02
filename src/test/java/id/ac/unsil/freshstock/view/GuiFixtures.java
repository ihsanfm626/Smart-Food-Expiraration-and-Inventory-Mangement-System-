package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.*;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Fixture hanya dalam memori: tidak membuka koneksi atau membuat akun nyata. */
final class GuiFixtures {
    final AdminSession session = new AdminSession();
    final List<String> errors = new CopyOnWriteArrayList<>();
    final AtomicInteger previewCalls = new AtomicInteger();
    final AtomicReference<java.util.concurrent.CountDownLatch> previewRelease = new AtomicReference<>();
    final AtomicReference<FoodProduct> createdProduct = new AtomicReference<>();
    final AtomicReference<String> createdCategory = new AtomicReference<>();
    final AtomicReference<LocalDateTime> historyFrom = new AtomicReference<>(), historyTo = new AtomicReference<>();
    final LocalDate today = LocalDate.of(2026, 11, 30);
    final Category category = new Category(1, "Bahan segar");
    final FoodProduct product = new FreshFood(1, "GUI-001", "Susu segar", category, new BigDecimal("20000"), 5, 20, StorageType.CHILLER, true);
    final InventoryBatch batch = new InventoryBatch(1, product, "GUI-A", today.plusDays(2), StorageType.CHILLER, 4, new BigDecimal("12000"));
    final SmartInventoryService smart = new SmartInventoryService();
    final AuthController auth = new AuthController(new AuthService() {
        @Override public Optional<Admin> login(String name, String password) { return Optional.of(new Admin(1, "gui-test", "in-memory-test-hash")); }
        @Override public Admin setupFirstAdmin(String name, String password) { return new Admin(1, name.strip(), "in-memory-test-hash"); }
    }, session);
    final ProductController products = new ProductController(session) {
        @Override public ControllerResult<List<FoodProduct>> loadProducts() { return ControllerResult.success(List.of(product)); }
        @Override public ControllerResult<List<FoodProduct>> searchProducts(String query) { return loadProducts(); }
        @Override public ControllerResult<List<Category>> loadCategories() { return ControllerResult.success(List.of(category)); }
        @Override public ControllerResult<Category> createCategory(String name) {
            if (name.isBlank()) { return ControllerResult.failure(ControllerResult.Code.VALIDATION_ERROR, "Nama wajib diisi"); }
            createdCategory.set(name); return ControllerResult.success(new Category(2, name));
        }
        @Override public ControllerResult<FoodProduct> createProduct(FoodProduct value) { createdProduct.set(value); return ControllerResult.success(value); }
    };
    final InventoryController inventory = new InventoryController(session) {
        @Override public ControllerResult<DashboardService.DashboardView> loadDashboard() {
            return ControllerResult.success(new DashboardService().summarize(List.of(product), List.of(category), List.of(batch), List.of(), today));
        }
        @Override public ControllerResult<SmartInventoryService.SmartView> loadSmartInventory(Long id, BatchStatus status) {
            return ControllerResult.success(smart.summarize(List.of(product), List.of(batch), today));
        }
        @Override public ControllerResult<List<SmartInventoryService.BatchView>> loadBatches(Long id, BatchStatus status) {
            return ControllerResult.success(smart.describe(List.of(batch), today));
        }
        @Override public ControllerResult<List<SmartInventoryService.ProductStock>> loadProductStocks() {
            return ControllerResult.success(List.of(new SmartInventoryService.ProductStock(1, 4, 4)));
        }
        @Override public ControllerResult<SalePreview> previewSale(long id, int qty) {
            previewCalls.incrementAndGet();
            if (previewRelease.get() != null) {
                try { if (!previewRelease.get().await(5, java.util.concurrent.TimeUnit.SECONDS)) { throw new IllegalStateException("Preview fixture timeout"); } }
                catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new IllegalStateException(exception); }
            }
            var detail = new HistoryService.DetailView(0, 1, "GUI-A", batch.getExpiryDate(), StorageType.CHILLER,
                    qty, batch.getUnitCost(), new BigDecimal("10000"), 50, new BigDecimal("10000").multiply(BigDecimal.valueOf(qty)));
            return ControllerResult.success(new SalePreview(id, qty, today.atStartOfDay(), List.of(detail), detail.subtotal()));
        }
        @Override public ControllerResult<HistoryPage> loadHistory(TransactionType type, Long id, LocalDateTime from, LocalDateTime to) {
            historyFrom.set(from); historyTo.set(to);
            return ControllerResult.success(new HistoryPage(List.of(), new HistoryService().summarize(List.of())));
        }
    };
    final UiContext context = new UiContext(auth, products, inventory, (owner, message) -> errors.add(message));
    GuiFixtures() { auth.login("gui-test", "memory-only"); }
}
