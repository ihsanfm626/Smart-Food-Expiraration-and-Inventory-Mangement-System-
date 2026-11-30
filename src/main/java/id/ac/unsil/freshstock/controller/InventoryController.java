package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Stok, dashboard, smart inventory, dan riwayat; tidak menjalankan SQL atau Swing. */
public class InventoryController extends ControllerSupport {

    private final InventoryService inventory;
    private final SmartInventoryService smart;
    private final DashboardService dashboard;
    private final HistoryService history;
    private final AtomicLong previewVersion = new AtomicLong();
    private final AtomicReference<PreviewEntry> preview = new AtomicReference<>();

    public InventoryController(AdminSession session) {
        this(session, new InventoryService(), new SmartInventoryService(), new DashboardService(), new HistoryService());
    }

    public InventoryController(AdminSession session, InventoryService inventory, SmartInventoryService smart,
            DashboardService dashboard, HistoryService history) {
        super(session);
        this.inventory = Objects.requireNonNull(inventory); this.smart = Objects.requireNonNull(smart);
        this.dashboard = Objects.requireNonNull(dashboard); this.history = Objects.requireNonNull(history);
    }

    public ControllerResult<DashboardService.DashboardView> loadDashboard() {
        return authenticated(state -> dashboard.loadDashboard());
    }

    public ControllerResult<SmartInventoryService.SmartView> loadSmartInventory(Long productId, BatchStatus status) {
        return authenticated(state -> smart.loadSmartInventory(productId, status));
    }

    public ControllerResult<List<SmartInventoryService.BatchView>> loadBatches(Long productId, BatchStatus status) {
        return authenticated(state -> smart.loadSmartInventory(productId, status).batches());
    }

    public ControllerResult<List<SmartInventoryService.ProductStock>> loadProductStocks() {
        return authenticated(state -> smart.loadProductStocks());
    }

    public ControllerResult<HistoryService.TransactionView> receiveStock(long productId, String batchCode, LocalDate expiryDate,
            StorageType storage, int qty, BigDecimal unitCost) {
        invalidatePreview();
        return authenticated(state -> {
            requirePositive(productId, "ID produk");
            return history.describe(inventory.receiveStock(productId, batchCode, expiryDate, storage, qty, unitCost, state.admin().id()));
        });
    }

    public ControllerResult<SalePreview> previewSale(long productId, int qty) {
        long request = invalidatePreview();
        return authenticated(state -> {
            requirePositive(productId, "ID produk"); requirePositive(qty, "Jumlah barang");
            StockTransaction planned = inventory.previewSale(productId, qty);
            synchronized (preview) {
                if (previewVersion.get() != request) { throw new ValidationException("Preview sudah digantikan. Buat preview baru."); }
                preview.set(new PreviewEntry(state.version(), productId, qty, planned));
            }
            return new SalePreview(productId, qty, planned.getCreatedAt(), history.describeDetails(planned.getDetails()), planned.totalSale());
        });
    }

    /** Konfirmasi memakai preview internal satu kali; ID admin selalu diambil dari sesi. */
    public ControllerResult<HistoryService.TransactionView> sell(long productId, int qty) {
        PreviewEntry expected;
        synchronized (preview) {
            previewVersion.incrementAndGet();
            expected = preview.getAndSet(null);
        }
        return authenticated(state -> {
            requirePositive(productId, "ID produk"); requirePositive(qty, "Jumlah barang");
            if (expected == null || expected.sessionVersion() != state.version()
                    || expected.productId() != productId || expected.quantity() != qty) {
                throw new ValidationException("Buat preview baru untuk produk dan jumlah ini sebelum konfirmasi.");
            }
            return history.describe(inventory.sell(productId, qty, expected.transaction(), state.admin().id()));
        });
    }

    public ControllerResult<HistoryService.TransactionView> dispose(long batchId, int qty) {
        invalidatePreview();
        return authenticated(state -> {
            requirePositive(batchId, "ID batch");
            return history.describe(inventory.dispose(batchId, qty, state.admin().id()));
        });
    }

    public ControllerResult<HistoryPage> loadHistory(TransactionType type, Long productId, LocalDateTime from, LocalDateTime to) {
        return authenticated(state -> {
            List<HistoryService.TransactionView> values = history.findByFilter(type, productId, from, to);
            return new HistoryPage(values, history.summarize(values));
        });
    }

    public ControllerResult<Optional<HistoryService.TransactionView>> findTransaction(long id) {
        return authenticated(state -> { requirePositive(id, "ID transaksi"); return history.findById(id); });
    }

    private long invalidatePreview() {
        synchronized (preview) {
            long version = previewVersion.incrementAndGet();
            preview.set(null);
            return version;
        }
    }

    private record PreviewEntry(long sessionVersion, long productId, int quantity, StockTransaction transaction) { }

    public record SalePreview(long productId, int quantity, LocalDateTime calculatedAt,
            List<HistoryService.DetailView> details, BigDecimal totalSale) {
        public SalePreview { details = List.copyOf(details); }
    }

    public record HistoryPage(List<HistoryService.TransactionView> transactions, HistoryService.Summary summary) {
        public HistoryPage { transactions = List.copyOf(transactions); }
    }
}
