package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Data umum produk; stok dan tanggal kedaluwarsa dimiliki batch, bukan produk.
 */
public abstract class FoodProduct {

    private final long id;
    private final String sku;
    private String name;
    private Category category;
    private BigDecimal sellingPrice;
    private int minStock;
    private int targetStock;
    private final StorageType requiredStorage;
    private boolean active;

    public FoodProduct(String sku, String name, Category category,
            BigDecimal sellingPrice, int minStock, int targetStock,
            StorageType requiredStorage) {
        this(0, sku, name, category, sellingPrice, minStock, targetStock,
                requiredStorage, true);
    }

    /**
     * Constructor data lengkap; id 0 menandakan produk belum tersimpan.
     */
    public FoodProduct(long id, String sku, String name, Category category,
            BigDecimal sellingPrice, int minStock, int targetStock,
            StorageType requiredStorage, boolean active) {
        if (id < 0) {
            throw new ValidationException("ID produk tidak boleh negatif.");
        }
        if (requiredStorage == null) {
            throw new ValidationException("Syarat penyimpanan wajib diisi.");
        }
        validateCategory(category);
        validateStockLimits(minStock, targetStock);

        this.id = id;
        this.sku = validateText(sku, "SKU", 50);
        this.name = validateText(name, "Nama produk", 150);
        this.category = category;
        this.sellingPrice = validatePrice(sellingPrice);
        this.minStock = minStock;
        this.targetStock = targetStock;
        this.requiredStorage = requiredStorage;
        this.active = active;
    }

    /**
     * Mengembalikan 0 untuk days <= 0; penjualan kedaluwarsa harus ditolak service.
     */
    public abstract int discountPercent(long days);

    public abstract FoodType getType();

    /**
     * Menghitung harga per unit dengan pembulatan HALF_UP ke rupiah utuh.
     * Hasil ini bukan penentu kelayakan jual batch.
     */
    public BigDecimal discountedPrice(long days) {
        return sellingPrice.multiply(BigDecimal.valueOf(100 - discountPercent(days)))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
    }

    public long getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = validateText(name, "Nama produk", 150);
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        validateCategory(category);
        this.category = category;
    }

    public BigDecimal getSellingPrice() {
        return sellingPrice;
    }

    public void setSellingPrice(BigDecimal sellingPrice) {
        this.sellingPrice = validatePrice(sellingPrice);
    }

    public int getMinStock() {
        return minStock;
    }

    public int getTargetStock() {
        return targetStock;
    }

    /**
     * Mengubah kedua batas sekaligus agar target selalu lebih besar dari minimum.
     */
    public void setStockLimits(int minStock, int targetStock) {
        validateStockLimits(minStock, targetStock);
        this.minStock = minStock;
        this.targetStock = targetStock;
    }

    public StorageType getRequiredStorage() {
        return requiredStorage;
    }

    public boolean isActive() {
        return active;
    }

    /**
     * Service harus memastikan semua saldo batch nol sebelum menonaktifkan produk.
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    private static String validateText(String value, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(label + " wajib diisi.");
        }
        String normalized = value.strip();
        if (normalized.length() > maxLength) {
            throw new ValidationException(label + " maksimal " + maxLength + " karakter.");
        }
        return normalized;
    }

    private static void validateCategory(Category category) {
        if (category == null) {
            throw new ValidationException("Kategori wajib diisi.");
        }
    }

    private static BigDecimal validatePrice(BigDecimal price) {
        if (price == null || price.signum() <= 0) {
            throw new ValidationException("Harga jual harus lebih dari nol.");
        }
        BigDecimal wholePrice;
        try {
            wholePrice = price.setScale(0, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidationException("Harga jual harus berupa rupiah utuh.", exception);
        }
        if (wholePrice.precision() > 15) {
            throw new ValidationException("Harga jual maksimal 15 digit sesuai database.");
        }
        return wholePrice;
    }

    private static void validateStockLimits(int minStock, int targetStock) {
        if (minStock < 0 || targetStock <= minStock) {
            throw new ValidationException(
                    "Minimum stok tidak boleh negatif dan target harus lebih besar dari minimum.");
        }
    }
}
