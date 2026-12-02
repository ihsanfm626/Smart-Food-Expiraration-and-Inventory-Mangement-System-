package id.ac.unsil.freshstock.model;

import java.math.BigDecimal;

/**
 * Produk makanan kemasan dengan aturan diskon PACKAGED.
 */
public class PackagedFood extends FoodProduct {

    public PackagedFood(String sku, String name, Category category,
            BigDecimal sellingPrice, int minStock, int targetStock,
            StorageType requiredStorage) {
        super(sku, name, category, sellingPrice, minStock, targetStock, requiredStorage);
    }

    public PackagedFood(long id, String sku, String name, Category category,
            BigDecimal sellingPrice, int minStock, int targetStock,
            StorageType requiredStorage, boolean active) {
        super(id, sku, name, category, sellingPrice, minStock, targetStock,
                requiredStorage, active);
    }

    @Override
    public int discountPercent(long days) {
        if (days <= 0 || days > 14) {
            return 0;
        }
        if (days <= 3) {
            return 30;
        }
        if (days <= 7) {
            return 15;
        }
        return 5;
    }

    @Override
    public FoodType getType() {
        return FoodType.PACKAGED;
    }
}
