package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.InsufficientStockException;
import id.ac.unsil.freshstock.exception.ValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Stok per batch dengan tanggal kedaluwarsa dan kondisi penyimpanan aktual.
 */
public class InventoryBatch {

    private final long id;
    private final FoodProduct product;
    private final String batchCode;
    private final LocalDate expiryDate;
    private final StorageType actualStorage;
    private int quantity;
    private final BigDecimal unitCost;

    /**
     * Membuat stok masuk baru. today adalah tanggal pencatatan lokal Asia/Jakarta
     * yang diberikan pemanggil agar validasi tanggal dapat diuji.
     */
    public InventoryBatch(FoodProduct product, String batchCode, LocalDate expiryDate,
            StorageType actualStorage, int quantity, BigDecimal unitCost, LocalDate today) {
        this(0, product, batchCode, expiryDate, actualStorage, quantity, unitCost);
        validateToday(today);
        if (quantity <= 0) {
            throw new ValidationException("Jumlah stok masuk harus lebih dari nol.");
        }
        if (!expiryDate.isAfter(today)) {
            throw new ValidationException("Tanggal kedaluwarsa harus setelah tanggal pencatatan.");
        }
    }

    /**
     * Memuat keadaan batch, termasuk batch kedaluwarsa atau habis.
     * Constructor ini tidak memvalidasi aturan penerimaan stok baru.
     */
    public InventoryBatch(long id, FoodProduct product, String batchCode,
            LocalDate expiryDate, StorageType actualStorage, int quantity, BigDecimal unitCost) {
        if (id < 0) {
            throw new ValidationException("ID batch tidak boleh negatif.");
        }
        if (product == null) {
            throw new ValidationException("Produk wajib diisi.");
        }
        if (batchCode == null || batchCode.isBlank()) {
            throw new ValidationException("Kode batch wajib diisi.");
        }
        String normalizedCode = batchCode.strip();
        if (normalizedCode.length() > 50) {
            throw new ValidationException("Kode batch maksimal 50 karakter.");
        }
        if (expiryDate == null) {
            throw new ValidationException("Tanggal kedaluwarsa wajib diisi.");
        }
        if (actualStorage == null) {
            throw new ValidationException("Kondisi penyimpanan aktual wajib diisi.");
        }
        if (quantity < 0) {
            throw new ValidationException("Jumlah stok tidak boleh negatif.");
        }

        this.id = id;
        this.product = product;
        this.batchCode = normalizedCode;
        this.expiryDate = expiryDate;
        this.actualStorage = actualStorage;
        this.quantity = quantity;
        this.unitCost = validateUnitCost(unitCost);
    }

    public long getId() {
        return id;
    }

    public FoodProduct getProduct() {
        return product;
    }

    public String getBatchCode() {
        return batchCode;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public StorageType getActualStorage() {
        return actualStorage;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public long daysRemaining(LocalDate today) {
        validateToday(today);
        return ChronoUnit.DAYS.between(today, expiryDate);
    }

    public boolean isSellable(LocalDate today) {
        long days = daysRemaining(today);
        return days > 0 && quantity > 0 && actualStorage == product.getRequiredStorage();
    }

    public BatchStatus status(LocalDate today) {
        long days = daysRemaining(today);
        if (quantity == 0) {
            return BatchStatus.HABIS;
        }
        if (days <= 0) {
            return BatchStatus.KEDALUWARSA;
        }
        if (actualStorage != product.getRequiredStorage()) {
            return BatchStatus.KARANTINA;
        }
        if (days <= 3) {
            return BatchStatus.PRIORITAS;
        }
        if (days <= 7) {
            return BatchStatus.MENDEKATI;
        }
        if (days <= 14) {
            return BatchStatus.PERHATIAN;
        }
        return BatchStatus.AMAN;
    }

    /**
     * Diskon hanya tersedia untuk batch layak jual; aturan mengikuti tipe produk.
     */
    public int discountPercent(LocalDate today) {
        validateSellable(today);
        return product.discountPercent(daysRemaining(today));
    }

    public BigDecimal discountedPrice(LocalDate today) {
        validateSellable(today);
        return product.discountedPrice(daysRemaining(today));
    }

    /**
     * Mengurangi saldo fisik, termasuk untuk disposal batch tidak layak jual.
     * Service harus memvalidasi jenis transaksi sebelum memanggil method ini.
     */
    public void decrease(int qty) {
        if (qty <= 0) {
            throw new ValidationException("Jumlah pengurangan stok harus lebih dari nol.");
        }
        if (qty > quantity) {
            throw new InsufficientStockException("Stok batch tidak mencukupi jumlah yang diminta.");
        }
        quantity -= qty;
    }

    /**
     * Jalur pengurangan untuk penjualan yang menolak batch tidak layak jual.
     */
    public void decreaseForSale(int qty, LocalDate today) {
        validateSellable(today);
        decrease(qty);
    }

    private void validateSellable(LocalDate today) {
        if (!isSellable(today)) {
            throw new ValidationException("Batch kedaluwarsa, karantina, atau habis tidak dapat dijual.");
        }
    }

    private static void validateToday(LocalDate today) {
        if (today == null) {
            throw new ValidationException("Tanggal acuan wajib diisi.");
        }
    }

    private static BigDecimal validateUnitCost(BigDecimal unitCost) {
        if (unitCost == null || unitCost.signum() <= 0) {
            throw new ValidationException("Harga pokok harus lebih dari nol.");
        }
        BigDecimal wholeCost;
        try {
            wholeCost = unitCost.setScale(0, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidationException("Harga pokok harus berupa rupiah utuh.", exception);
        }
        if (wholeCost.precision() > 15) {
            throw new ValidationException("Harga pokok maksimal 15 digit sesuai database.");
        }
        return wholeCost;
    }
}
