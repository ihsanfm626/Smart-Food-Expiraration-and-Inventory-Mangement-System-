package id.ac.unsil.freshstock.model;

import java.math.BigDecimal;

/**
 * Produk makanan segar dengan aturan diskon FRESH.
 */
public class FreshFood extends FoodProduct {

    public FreshFood(String sku, String name, Category category,
            BigDecimal sellingPrice, int minStock, int targetStock,
            StorageType requiredStorage) {
        super(sku, name, category, sellingPrice, minStock, targetStock, requiredStorage);
    }

    public FreshFood(long id, String sku, String name, Category category,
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
            return 50;
        }
        if (days <= 7) {
            return 25;
        }
        return 10;
    }

    @Override
    public FoodType getType() {
        return FoodType.FRESH;
    }
}
