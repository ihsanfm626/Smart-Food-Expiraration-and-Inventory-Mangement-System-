package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Riwayat hanya baca; semua nominal berasal dari snapshot detail transaksi. */
public class HistoryService {

    private final TransactionRepository repository;

    public HistoryService() { this(new TransactionRepository()); }

    public HistoryService(TransactionRepository repository) { this.repository = Objects.requireNonNull(repository); }

    public List<TransactionView> findAll() { return describeAll(repository.findAll()); }

    public Optional<TransactionView> findById(long id) {
        if (id <= 0) { throw new ValidationException("ID transaksi harus positif."); }
        return repository.findById(id).map(this::describe);
    }

    /** Periode awal inklusif dan akhir eksklusif, sama dengan kontrak repository. */
    public List<TransactionView> findByFilter(TransactionType type, Long productId, LocalDateTime from, LocalDateTime to) {
        if (productId != null && productId <= 0) { throw new ValidationException("ID produk harus positif."); }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new ValidationException("Awal periode harus sebelum akhir periode.");
        }
        return describeAll(repository.findByFilter(type, productId, from, to));
    }

    public List<TransactionView> describeAll(List<StockTransaction> transactions) {
        if (transactions == null || transactions.stream().anyMatch(Objects::isNull)) {
            throw new ValidationException("Daftar transaksi wajib valid.");
        }
        return transactions.stream().map(this::describe).toList();
    }

    public TransactionView describe(StockTransaction transaction) {
        if (transaction == null || transaction.getAdmin() == null) {
            throw new ValidationException("Riwayat memerlukan transaksi dengan admin pencatat.");
        }
        List<DetailView> details = describeDetails(transaction.getDetails());
        long quantity = details.stream().mapToLong(DetailView::quantity).sum();
        BigDecimal cost = details.stream().map(value -> value.unitCost().multiply(BigDecimal.valueOf(value.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TransactionView(transaction.getId(), transaction.getType(), transaction.getProduct().getId(),
                transaction.getProduct().getSku(), transaction.getProduct().getName(), transaction.getAdmin().getId(),
                transaction.getAdmin().getUsername(), transaction.getCreatedAt(), details, quantity, transaction.totalSale(), cost);
    }

    public List<DetailView> describeDetails(List<TransactionDetail> details) {
        if (details == null || details.stream().anyMatch(Objects::isNull)) { throw new ValidationException("Detail transaksi wajib valid."); }
        return details.stream().map(detail -> new DetailView(detail.getId(), detail.getBatch().getId(),
                detail.getBatch().getBatchCode(), detail.getBatch().getExpiryDate(), detail.getBatch().getActualStorage(),
                detail.getQuantity(), detail.getUnitCost(), detail.getUnitSalePrice(), detail.getDiscountPercent(), detail.subtotal())).toList();
    }

    public Summary summarize(List<TransactionView> transactions) {
        if (transactions == null || transactions.stream().anyMatch(Objects::isNull)) { throw new ValidationException("Daftar riwayat wajib valid."); }
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal disposal = BigDecimal.ZERO;
        long quantity = 0;
        for (TransactionView transaction : transactions) {
            quantity += transaction.quantity();
            sales = sales.add(transaction.totalSale());
            if (transaction.type() == TransactionType.DISPOSAL) { disposal = disposal.add(transaction.totalCost()); }
        }
        return new Summary(transactions.size(), quantity, sales, disposal);
    }

    public record DetailView(long id, long batchId, String batchCode, LocalDate expiryDate, StorageType storage,
            int quantity, BigDecimal unitCost, BigDecimal unitSalePrice, int discountPercent, BigDecimal subtotal) { }

    public record TransactionView(long id, TransactionType type, long productId, String sku, String productName,
            long adminId, String adminUsername, LocalDateTime createdAt, List<DetailView> details,
            long quantity, BigDecimal totalSale, BigDecimal totalCost) {
        public TransactionView { details = List.copyOf(details); }
    }

    public record Summary(long transactionCount, long quantity, BigDecimal totalSale, BigDecimal disposalCost) { }
}
