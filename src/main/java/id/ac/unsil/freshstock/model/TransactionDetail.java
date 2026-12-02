package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Detail transaksi dengan snapshot nominal yang tidak mengikuti perubahan harga produk.
 */
public final class TransactionDetail {

    private final long id;
    private final InventoryBatch batch;
    private final int quantity;
    private final BigDecimal unitCost;
    private final BigDecimal unitSalePrice;
    private final int discountPercent;

    public TransactionDetail(InventoryBatch batch, int quantity, BigDecimal unitCost,
            BigDecimal unitSalePrice, int discountPercent) {
        this(0, batch, quantity, unitCost, unitSalePrice, discountPercent);
    }

    /**
     * unitSalePrice adalah harga akhir setelah diskon, bukan harga master produk.
     * Nilai id 0 menandakan detail belum tersimpan.
     */
    public TransactionDetail(long id, InventoryBatch batch, int quantity,
            BigDecimal unitCost, BigDecimal unitSalePrice, int discountPercent) {
        if (id < 0) {
            throw new ValidationException("ID detail transaksi tidak boleh negatif.");
        }
        if (batch == null) {
            throw new ValidationException("Batch transaksi wajib diisi.");
        }
        if (quantity <= 0) {
            throw new ValidationException("Jumlah detail transaksi harus lebih dari nol.");
        }
        if (discountPercent < 0 || discountPercent > 100) {
            throw new ValidationException("Persentase diskon harus antara 0 dan 100.");
        }

        this.id = id;
        this.batch = batch;
        this.quantity = quantity;
        this.unitCost = validateMoney(unitCost, "Harga pokok", false);
        this.unitSalePrice = validateMoney(unitSalePrice, "Harga jual akhir", true);
        this.discountPercent = discountPercent;
    }

    public long getId() {
        return id;
    }

    public InventoryBatch getBatch() {
        return batch;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getUnitSalePrice() {
        return unitSalePrice;
    }

    public int getDiscountPercent() {
        return discountPercent;
    }

    /**
     * Subtotal penjualan menggunakan harga snapshot; diskon tidak diterapkan ulang.
     */
    public BigDecimal subtotal() {
        return unitSalePrice.multiply(BigDecimal.valueOf(quantity));
    }

    private static BigDecimal validateMoney(BigDecimal value, String label, boolean allowZero) {
        if (value == null || value.signum() < 0 || (!allowZero && value.signum() == 0)) {
            throw new ValidationException(label + (allowZero
                    ? " tidak boleh kosong atau negatif." : " harus lebih dari nol."));
        }
        BigDecimal wholeValue;
        try {
            wholeValue = value.setScale(0, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidationException(label + " harus berupa rupiah utuh.", exception);
        }
        if (wholeValue.precision() > 15) {
            throw new ValidationException(label + " maksimal 15 digit sesuai database.");
        }
        return wholeValue;
    }
}
