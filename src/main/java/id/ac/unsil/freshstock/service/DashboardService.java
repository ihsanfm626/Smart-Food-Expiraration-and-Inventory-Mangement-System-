package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Ringkasan dashboard dalam satu transaksi baca sehingga sumber datanya konsisten. */
public class DashboardService {

    private final ProductRepository products = new ProductRepository();
    private final CategoryRepository categories = new CategoryRepository();
    private final BatchRepository batches = new BatchRepository();
    private final TransactionRepository transactions = new TransactionRepository();
    private final JdbcTransaction jdbc = new JdbcTransaction();
    private final SmartInventoryService smart = new SmartInventoryService();
    private final HistoryService history = new HistoryService();
    private final Clock clock;

    public DashboardService() { this(Clock.system(ZoneId.of("Asia/Jakarta"))); }

    public DashboardService(Clock clock) { this.clock = Objects.requireNonNull(clock).withZone(ZoneId.of("Asia/Jakarta")); }

    public DashboardView loadDashboard() {
        return jdbc.execute(connection -> summarize(products.findAll(connection), categories.findAll(connection),
                batches.findAll(connection), transactions.findAll(connection), LocalDate.now(clock)));
    }

    public DashboardView summarize(List<FoodProduct> products, List<Category> categories,
            List<InventoryBatch> batches, List<StockTransaction> transactions, LocalDate today) {
        if (categories == null || categories.stream().anyMatch(Objects::isNull)) {
            throw new ValidationException("Daftar kategori wajib valid.");
        }
        SmartInventoryService.SmartView inventory = smart.summarize(products, batches, today);
        Map<BatchStatus, Long> counts = new EnumMap<>(BatchStatus.class);
        for (BatchStatus status : BatchStatus.values()) { counts.put(status, 0L); }
        for (InventoryBatch batch : batches) { counts.merge(batch.status(today), 1L, Long::sum); }
        List<ProductInfo> nearProducts = inventory.nearExpiry().stream()
                .map(batch -> new ProductInfo(batch.productId(), batch.sku(), batch.productName())).distinct().toList();
        List<HistoryService.TransactionView> historyViews = history.describeAll(transactions);
        return new DashboardView(today, products.size(), products.stream().filter(FoodProduct::isActive).count(), categories.size(),
                inventory.physicalStock(), inventory.sellableStock(), counts, inventory.prioritized(), inventory.nearExpiry(),
                nearProducts, inventory.restock(), inventory.potentialLoss(), historyViews, history.summarize(historyViews));
    }

    public record ProductInfo(long id, String sku, String name) { }

    public record DashboardView(LocalDate date, long productCount, long activeProductCount, long categoryCount,
            long physicalStock, long sellableStock, Map<BatchStatus, Long> batchStatusCounts,
            List<SmartInventoryService.BatchView> prioritized, List<SmartInventoryService.BatchView> nearExpiry,
            List<ProductInfo> nearExpiryProducts, List<SmartInventoryService.RestockRecommendation> restock,
            BigDecimal potentialLoss, List<HistoryService.TransactionView> transactions, HistoryService.Summary transactionSummary) {
        public DashboardView {
            batchStatusCounts = Map.copyOf(batchStatusCounts); prioritized = List.copyOf(prioritized);
            nearExpiry = List.copyOf(nearExpiry); nearExpiryProducts = List.copyOf(nearExpiryProducts);
            restock = List.copyOf(restock); transactions = List.copyOf(transactions);
        }
    }
}
