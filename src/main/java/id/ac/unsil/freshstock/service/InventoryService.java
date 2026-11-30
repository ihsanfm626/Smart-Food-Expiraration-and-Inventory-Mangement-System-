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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/** Operasi stok atomic; seluruh repository dalam satu operasi memakai koneksi yang sama. */
public class InventoryService {

    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");
    private final ProductRepository products;
    private final BatchRepository batches;
    private final TransactionRepository transactions;
    private final AdminRepository admins;
    private final JdbcTransaction jdbc;
    private final Clock clock;
    private final SmartInventoryService smart = new SmartInventoryService();

    public InventoryService() {
        this(Clock.system(JAKARTA));
    }

    public InventoryService(Clock clock) {
        this(new ProductRepository(), new BatchRepository(), new TransactionRepository(),
                new AdminRepository(), new JdbcTransaction(), clock);
    }

    InventoryService(ProductRepository products, BatchRepository batches, TransactionRepository transactions,
            AdminRepository admins, JdbcTransaction jdbc, Clock clock) {
        this.products = Objects.requireNonNull(products);
        this.batches = Objects.requireNonNull(batches);
        this.transactions = Objects.requireNonNull(transactions);
        this.admins = Objects.requireNonNull(admins);
        this.jdbc = Objects.requireNonNull(jdbc);
        this.clock = Objects.requireNonNull(clock).withZone(JAKARTA);
    }

    public StockTransaction receiveStock(long productId, String batchCode, LocalDate expiryDate,
            StorageType actualStorage, int qty, BigDecimal unitCost, long adminId) {
        requireQuantity(qty);
        return write(connection -> {
            FoodProduct product = requireProduct(connection, productId, true);
            requireActive(product);
            LocalDateTime now = LocalDateTime.now(clock);
            InventoryBatch candidate = new InventoryBatch(product, batchCode, expiryDate, actualStorage,
                    qty, unitCost, now.toLocalDate());
            Admin admin = requireAdmin(connection, adminId);
            if (batches.findByCode(connection, productId, candidate.getBatchCode()).isPresent()) {
                throw new ValidationException("Kode batch sudah digunakan untuk produk ini.");
            }
            long id = batches.insert(connection, candidate);
            InventoryBatch saved = new InventoryBatch(id, product, candidate.getBatchCode(), expiryDate,
                    actualStorage, qty, candidate.getUnitCost());
            StockTransaction incoming = new StockTransaction(TransactionType.IN, product, admin, now);
            incoming.addDetail(new TransactionDetail(saved, qty, saved.getUnitCost(), BigDecimal.ZERO, 0));
            return save(connection, incoming);
        });
    }

    /** Preview tidak menulis stok/riwayat dan tidak memerlukan admin pencatat. */
    public StockTransaction previewSale(long productId, int qty) {
        requireQuantity(qty);
        return jdbc.execute(connection -> {
            FoodProduct product = requireProduct(connection, productId, false);
            requireActive(product);
            List<InventoryBatch> available = batches.findByProduct(connection, productId);
            return allocate(product, available, qty, LocalDateTime.now(clock));
        });
    }

    public StockTransaction sell(long productId, int qty, StockTransaction expectedPreview, long adminId) {
        requireQuantity(qty);
        if (expectedPreview == null) { throw new ValidationException("Preview penjualan wajib dibuat terlebih dahulu."); }
        return write(connection -> {
            FoodProduct product = requireProduct(connection, productId, true);
            requireActive(product);
            // Urutan lock: produk, lalu batch berdasarkan ID, sebelum alokasi FEFO.
            List<InventoryBatch> locked = batches.findByProductForUpdate(connection, productId);
            LocalDateTime now = LocalDateTime.now(clock);
            StockTransaction current = allocate(product, locked, qty, now);
            requireMatchingPreview(expectedPreview, current);
            Admin admin = requireAdmin(connection, adminId);
            StockTransaction sale = new StockTransaction(TransactionType.SALE, product, admin, now);
            for (TransactionDetail detail : current.getDetails()) {
                InventoryBatch batch = detail.getBatch();
                batch.decreaseForSale(detail.getQuantity(), now.toLocalDate());
                batches.updateQuantity(connection, batch.getId(), batch.getQuantity());
                sale.addDetail(detail);
            }
            return save(connection, sale);
        });
    }

    public StockTransaction dispose(long batchId, int qty, long adminId) {
        requireQuantity(qty);
        return write(connection -> {
            // Baca product_id dahulu; batch wajib dibaca ulang setelah lock produk.
            InventoryBatch reference = batches.findById(connection, batchId)
                    .orElseThrow(() -> new ValidationException("Batch tidak ditemukan."));
            FoodProduct product = requireProduct(connection, reference.getProduct().getId(), true);
            InventoryBatch batch = batches.findByIdForUpdate(connection, batchId)
                    .orElseThrow(() -> new ValidationException("Batch tidak ditemukan."));
            LocalDateTime now = LocalDateTime.now(clock);
            if (batch.getProduct().getId() != product.getId()) {
                throw new ValidationException("Produk batch berubah; ulangi operasi.");
            }
            boolean expired = batch.daysRemaining(now.toLocalDate()) <= 0;
            boolean quarantined = batch.getActualStorage() != product.getRequiredStorage();
            if (!expired && !quarantined) {
                throw new ValidationException("Disposal hanya diperbolehkan untuk batch kedaluwarsa atau karantina.");
            }
            Admin admin = requireAdmin(connection, adminId);
            batch.decrease(qty);
            batches.updateQuantity(connection, batchId, batch.getQuantity());
            StockTransaction disposal = new StockTransaction(TransactionType.DISPOSAL, product, admin, now);
            disposal.addDetail(new TransactionDetail(batch, qty, batch.getUnitCost(), BigDecimal.ZERO, 0));
            return save(connection, disposal);
        });
    }

    private StockTransaction allocate(FoodProduct product, List<InventoryBatch> source, int qty, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        List<InventoryBatch> sorted = smart.prioritize(source, today);
        StockTransaction preview = StockTransaction.preview(product, now);
        int remaining = qty;
        for (InventoryBatch batch : sorted) {
            int take = Math.min(remaining, batch.getQuantity());
            long days = batch.daysRemaining(today);
            // Gunakan produk hasil lock untuk harga terbaru, bukan relasi dari snapshot read sebelumnya.
            preview.addDetail(new TransactionDetail(batch, take, batch.getUnitCost(),
                    product.discountedPrice(days), product.discountPercent(days)));
            remaining -= take;
            if (remaining == 0) { break; }
        }
        if (remaining > 0) {
            throw new InsufficientStockException("Stok layak jual tidak mencukupi permintaan.");
        }
        return preview;
    }

    private void requireMatchingPreview(StockTransaction expected, StockTransaction current) {
        boolean matches = expected.getType() == TransactionType.SALE
                && expected.getProduct().getId() == current.getProduct().getId()
                && expected.getProduct().getSellingPrice().compareTo(current.getProduct().getSellingPrice()) == 0
                && expected.getDetails().size() == current.getDetails().size();
        if (matches) {
            for (int index = 0; index < current.getDetails().size(); index++) {
                TransactionDetail old = expected.getDetails().get(index);
                TransactionDetail fresh = current.getDetails().get(index);
                if (old.getBatch().getId() != fresh.getBatch().getId() || old.getQuantity() != fresh.getQuantity()
                        || old.getDiscountPercent() != fresh.getDiscountPercent()
                        || old.getUnitSalePrice().compareTo(fresh.getUnitSalePrice()) != 0
                        || old.getUnitCost().compareTo(fresh.getUnitCost()) != 0) {
                    matches = false;
                    break;
                }
            }
        }
        if (!matches) { throw new ValidationException("Data penjualan berubah. Buat preview baru sebelum konfirmasi."); }
    }

    private StockTransaction save(Connection connection, StockTransaction transaction) {
        long id = transactions.insert(connection, transaction);
        return transactions.findById(connection, id)
                .orElseThrow(() -> new DataAccessException("Transaksi tersimpan tidak dapat dibaca kembali."));
    }

    private FoodProduct requireProduct(Connection connection, long id, boolean lock) {
        return (lock ? products.findByIdForUpdate(connection, id) : products.findById(connection, id))
                .orElseThrow(() -> new ValidationException("Produk tidak ditemukan."));
    }

    private Admin requireAdmin(Connection connection, long id) {
        return admins.findById(connection, id)
                .orElseThrow(() -> new ValidationException("Admin pencatat tidak ditemukan."));
    }

    private <T> T write(JdbcTransaction.Work<T> work) {
        try {
            return jdbc.execute(work);
        } catch (DataAccessException exception) {
            if (exception.getCause() instanceof SQLException sql && sql.getErrorCode() == 1062) {
                throw new ValidationException("Kode batch sudah digunakan untuk produk ini.", exception);
            }
            throw exception;
        }
    }

    private static void requireActive(FoodProduct product) {
        if (!product.isActive()) { throw new ValidationException("Produk nonaktif tidak dapat menerima stok atau dijual."); }
    }

    private static void requireQuantity(int qty) {
        if (qty <= 0) { throw new ValidationException("Jumlah barang harus lebih dari nol."); }
    }
}
