package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Header transaksi yang memiliki kumpulan detail dan berhubungan dengan produk serta admin.
 */
public class StockTransaction {

    private final long id;
    private final TransactionType type;
    private final FoodProduct product;
    private final Admin admin;
    private final LocalDateTime createdAt;
    private final List<TransactionDetail> details = new ArrayList<>();

    public StockTransaction(TransactionType type, FoodProduct product, Admin admin,
            LocalDateTime createdAt) {
        this(0, type, product, admin, createdAt);
    }

    /**
     * createdAt diberikan pemanggil menggunakan waktu lokal Asia/Jakarta.
     * Nilai id 0 menandakan transaksi belum tersimpan.
     */
    public StockTransaction(long id, TransactionType type, FoodProduct product,
            Admin admin, LocalDateTime createdAt) {
        this(id, type, product, admin, createdAt, false);
    }

    /** Preview belum mempunyai admin pencatat dan tidak boleh disimpan. */
    public static StockTransaction preview(FoodProduct product, LocalDateTime createdAt) {
        return new StockTransaction(0, TransactionType.SALE, product, null, createdAt, true);
    }

    private StockTransaction(long id, TransactionType type, FoodProduct product,
            Admin admin, LocalDateTime createdAt, boolean preview) {
        if (id < 0) {
            throw new ValidationException("ID transaksi tidak boleh negatif.");
        }
        if (type == null) {
            throw new ValidationException("Jenis transaksi wajib diisi.");
        }
        if (product == null) {
            throw new ValidationException("Produk transaksi wajib diisi.");
        }
        if (admin == null && !preview) {
            throw new ValidationException("Admin pencatat transaksi wajib diisi.");
        }
        if (createdAt == null) {
            throw new ValidationException("Waktu transaksi wajib diisi.");
        }

        this.id = id;
        this.type = type;
        this.product = product;
        this.admin = admin;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public TransactionType getType() {
        return type;
    }

    public FoodProduct getProduct() {
        return product;
    }

    /** Null hanya untuk preview yang belum dikonfirmasi. */
    public Admin getAdmin() {
        return admin;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Salinan yang tidak dapat diubah; penambahan hanya melalui addDetail.
     */
    public List<TransactionDetail> getDetails() {
        return List.copyOf(details);
    }

    public void addDetail(TransactionDetail detail) {
        if (detail == null) {
            throw new ValidationException("Detail transaksi wajib diisi.");
        }
        FoodProduct batchProduct = detail.getBatch().getProduct();
        // Data tersimpan dapat dimuat sebagai object berbeda dengan ID yang sama.
        boolean sameProduct = product == batchProduct
                || (product.getId() > 0 && product.getId() == batchProduct.getId());
        if (!sameProduct) {
            throw new ValidationException("Produk batch harus sama dengan produk transaksi.");
        }
        if (type != TransactionType.SALE
                && (detail.getUnitSalePrice().signum() != 0 || detail.getDiscountPercent() != 0)) {
            throw new ValidationException("Transaksi IN dan DISPOSAL harus memiliki harga jual dan diskon nol.");
        }
        details.add(detail);
    }

    /**
     * Dipanggil setelah perakitan detail, sebelum transaksi disimpan.
     * Validasi saldo dan kelayakan batch menjadi tanggung jawab service.
     */
    public void validate() {
        if (admin == null) {
            throw new ValidationException("Preview penjualan belum dapat disimpan sebagai transaksi.");
        }
        if (details.isEmpty()) {
            throw new ValidationException("Transaksi harus memiliki minimal satu detail.");
        }
    }

    public BigDecimal totalSale() {
        if (type != TransactionType.SALE) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (TransactionDetail detail : details) {
            total = total.add(detail.subtotal());
        }
        return total;
    }
}
