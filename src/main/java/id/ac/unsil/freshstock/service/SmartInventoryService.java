package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.BatchRepository;
import id.ac.unsil.freshstock.repository.ProductRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Kebijakan smart inventory BR03-BR08; tidak mengubah stok atau membuat pesanan. */
public class SmartInventoryService {

    private static final Comparator<InventoryBatch> FEFO = Comparator
            .comparing(InventoryBatch::getExpiryDate).thenComparingLong(InventoryBatch::getId);
    private final ProductRepository products = new ProductRepository();
    private final BatchRepository batches = new BatchRepository();
    private final JdbcTransaction jdbc = new JdbcTransaction();
    private final Clock clock;

    public SmartInventoryService() { this(Clock.system(ZoneId.of("Asia/Jakarta"))); }

    public SmartInventoryService(Clock clock) {
        this.clock = Objects.requireNonNull(clock).withZone(ZoneId.of("Asia/Jakarta"));
    }

    public List<InventoryBatch> prioritize(List<InventoryBatch> batches, LocalDate today) {
        validate(batches, today);
        return batches.stream().filter(batch -> batch.isSellable(today)).sorted(FEFO).toList();
    }

    /** Kontrak OOD bertipe int; total agregat GUI memakai sellableStockTotal (long). */
    public int sellableStock(List<InventoryBatch> batches, LocalDate today) {
        try { return Math.toIntExact(sellableStockTotal(batches, today)); }
        catch (ArithmeticException exception) {
            throw new ValidationException("Total stok melebihi kapasitas int; gunakan agregat long.", exception);
        }
    }

    public long sellableStockTotal(List<InventoryBatch> batches, LocalDate today) {
        validate(batches, today);
        return batches.stream().filter(batch -> batch.isSellable(today)).mapToLong(InventoryBatch::getQuantity).sum();
    }

    public long physicalStock(List<InventoryBatch> batches) {
        validateBatches(batches);
        return batches.stream().mapToLong(InventoryBatch::getQuantity).sum();
    }

    public int recommendedRestock(FoodProduct product, List<InventoryBatch> batches, LocalDate today) {
        if (product == null) { throw new ValidationException("Produk wajib diisi."); }
        validate(batches, today);
        for (InventoryBatch batch : batches) {
            FoodProduct owner = batch.getProduct();
            if (owner != product && (product.getId() == 0 || product.getId() != owner.getId())) {
                throw new ValidationException("Daftar batch restock harus berasal dari produk yang sama.");
            }
        }
        if (!product.isActive()) { return 0; }
        long available = sellableStockTotal(batches, today);
        return available <= product.getMinStock()
                ? (int) Math.max(0L, product.getTargetStock() - available) : 0;
    }

    public BigDecimal potentialLoss(List<InventoryBatch> batches, LocalDate today) {
        validate(batches, today);
        BigDecimal loss = BigDecimal.ZERO;
        for (InventoryBatch batch : batches) {
            boolean atRisk = batch.daysRemaining(today) <= 7
                    || batch.getActualStorage() != batch.getProduct().getRequiredStorage();
            if (atRisk && batch.getQuantity() > 0) {
                // Satu batch dihitung sekali walaupun memenuhi kedua kondisi risiko.
                loss = loss.add(batch.getUnitCost().multiply(BigDecimal.valueOf(batch.getQuantity())));
            }
        }
        return loss;
    }

    /** Sisa 1-7 hari dengan stok positif, termasuk karantina bila tanggalnya mendekat. */
    public List<InventoryBatch> nearExpiry(List<InventoryBatch> batches, LocalDate today) {
        validate(batches, today);
        return batches.stream().filter(batch -> batch.getQuantity() > 0 && batch.daysRemaining(today) > 0
                && batch.daysRemaining(today) <= 7).sorted(FEFO).toList();
    }

    public List<InventoryBatch> filter(List<InventoryBatch> batches, Long productId, BatchStatus status, LocalDate today) {
        validate(batches, today);
        if (productId != null && productId <= 0) { throw new ValidationException("ID produk harus positif."); }
        return batches.stream().filter(batch -> productId == null || batch.getProduct().getId() == productId)
                .filter(batch -> status == null || batch.status(today) == status).sorted(FEFO).toList();
    }

    public List<BatchView> describe(List<InventoryBatch> batches, LocalDate today) {
        validate(batches, today);
        return batches.stream().map(batch -> {
            FoodProduct product = batch.getProduct();
            boolean sellable = batch.isSellable(today);
            return new BatchView(batch.getId(), product.getId(), product.getSku(), product.getName(), product.getType(),
                    batch.getBatchCode(), batch.getExpiryDate(), batch.daysRemaining(today), batch.status(today),
                    batch.getActualStorage(), product.getRequiredStorage(), batch.getQuantity(), batch.getUnitCost(), sellable,
                    sellable ? batch.discountPercent(today) : 0,
                    sellable ? Optional.of(batch.discountedPrice(today)) : Optional.empty(), potentialLoss(List.of(batch), today));
        }).toList();
    }

    public List<RestockRecommendation> restockRecommendations(List<FoodProduct> products,
            List<InventoryBatch> batches, LocalDate today) {
        validateProducts(products);
        validate(batches, today);
        return products.stream().map(product -> {
            List<InventoryBatch> owned = batches.stream()
                    .filter(batch -> batch.getProduct() == product
                            || (product.getId() > 0 && batch.getProduct().getId() == product.getId())).toList();
            int recommended = recommendedRestock(product, owned, today);
            return new RestockRecommendation(product.getId(), product.getSku(), product.getName(),
                    sellableStockTotal(owned, today), product.getMinStock(), product.getTargetStock(), recommended);
        }).filter(value -> value.recommendedQuantity() > 0)
                .sorted(Comparator.comparing(RestockRecommendation::sku).thenComparingLong(RestockRecommendation::productId)).toList();
    }

    public SmartView summarize(List<FoodProduct> products, List<InventoryBatch> batches, LocalDate today) {
        validateProducts(products);
        validate(batches, today);
        return new SmartView(today, describe(filter(batches, null, null, today), today), describe(prioritize(batches, today), today),
                describe(nearExpiry(batches, today), today), describe(filter(batches, null, BatchStatus.KEDALUWARSA, today), today),
                describe(filter(batches, null, BatchStatus.KARANTINA, today), today), restockRecommendations(products, batches, today),
                physicalStock(batches), sellableStockTotal(batches, today), potentialLoss(batches, today));
    }

    /** Filter status hanya untuk daftar batch; agregat/restock tetap memakai semua batch produk terpilih. */
    public SmartView loadSmartInventory(Long productId, BatchStatus status) {
        if (productId != null && productId <= 0) { throw new ValidationException("ID produk harus positif."); }
        return jdbc.execute(connection -> {
            List<FoodProduct> selectedProducts = products.findAll(connection).stream()
                    .filter(product -> productId == null || product.getId() == productId).toList();
            List<InventoryBatch> selectedBatches = batches.findAll(connection).stream()
                    .filter(batch -> productId == null || batch.getProduct().getId() == productId).toList();
            LocalDate today = LocalDate.now(clock);
            SmartView view = summarize(selectedProducts, selectedBatches, today);
            return new SmartView(today, describe(filter(selectedBatches, null, status, today), today), view.prioritized(),
                    view.nearExpiry(), view.expired(), view.quarantined(), view.restock(), view.physicalStock(),
                    view.sellableStock(), view.potentialLoss());
        });
    }

    private static void validate(List<InventoryBatch> batches, LocalDate today) {
        validateBatches(batches);
        if (today == null) { throw new ValidationException("Tanggal acuan wajib diisi."); }
    }

    private static void validateBatches(List<InventoryBatch> batches) {
        if (batches == null || batches.stream().anyMatch(Objects::isNull)) {
            throw new ValidationException("Daftar batch tidak boleh null atau berisi null.");
        }
    }

    private static void validateProducts(List<FoodProduct> products) {
        if (products == null || products.stream().anyMatch(Objects::isNull)) {
            throw new ValidationException("Daftar produk tidak boleh null atau berisi null.");
        }
    }

    public List<ProductStock> loadProductStocks() {
        return jdbc.execute(connection -> {
            List<FoodProduct> allProducts = products.findAll(connection);
            List<InventoryBatch> allBatches = batches.findAll(connection);
            LocalDate today = LocalDate.now(clock);
            return allProducts.stream().map(product -> {
                List<InventoryBatch> owned = allBatches.stream().filter(batch -> batch.getProduct().getId() == product.getId()).toList();
                return new ProductStock(product.getId(), physicalStock(owned), sellableStockTotal(owned, today));
            }).toList();
        });
    }

    public record ProductStock(long productId, long physicalStock, long sellableStock) { }

    public record BatchView(long id, long productId, String sku, String productName, FoodType foodType, String batchCode,
            LocalDate expiryDate, long daysRemaining, BatchStatus status, StorageType actualStorage, StorageType requiredStorage,
            int quantity, BigDecimal unitCost, boolean sellable, int discountPercent, Optional<BigDecimal> discountedPrice,
            BigDecimal potentialLoss) { }

    public record RestockRecommendation(long productId, String sku, String productName, long sellableStock,
            int minStock, int targetStock, int recommendedQuantity) { }

    public record SmartView(LocalDate date, List<BatchView> batches, List<BatchView> prioritized, List<BatchView> nearExpiry,
            List<BatchView> expired, List<BatchView> quarantined, List<RestockRecommendation> restock,
            long physicalStock, long sellableStock, BigDecimal potentialLoss) {
        public SmartView {
            batches = List.copyOf(batches); prioritized = List.copyOf(prioritized); nearExpiry = List.copyOf(nearExpiry);
            expired = List.copyOf(expired); quarantined = List.copyOf(quarantined); restock = List.copyOf(restock);
        }
    }
}
