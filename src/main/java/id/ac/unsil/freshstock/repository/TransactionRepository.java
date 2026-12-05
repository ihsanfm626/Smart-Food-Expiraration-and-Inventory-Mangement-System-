package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Admin;
import id.ac.unsil.freshstock.model.FoodProduct;
import id.ac.unsil.freshstock.model.StockTransaction;
import id.ac.unsil.freshstock.model.TransactionDetail;
import id.ac.unsil.freshstock.model.TransactionType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Menyimpan header beserta detail dan membaca riwayat tanpa mengubah stok.
 * Operasi tulis wajib memakai transaksi pemanggil tanpa commit/rollback/close.
 */
public class TransactionRepository {

    private static final String SELECT_TRANSACTION = "SELECT id, product_id, admin_id, type, created_at "
            + "FROM stock_transactions";

    private final AdminRepository adminRepository = new AdminRepository();
    private final ProductRepository productRepository = new ProductRepository();
    private final TransactionDetailRepository detailRepository = new TransactionDetailRepository();

    /**
     * Menyimpan header dan seluruh detail dalam satu Connection.
     * Pemanggil wajib rollback bila salah satu penyimpanan gagal.
     */
    public long insert(Connection connection, StockTransaction transaction) {
        JdbcTransaction.requireActive(connection);
        if (transaction == null) {
            throw new ValidationException("Transaksi wajib diisi.");
        }
        transaction.validate();
        String sql = "INSERT INTO stock_transactions (product_id, admin_id, type, created_at) VALUES (?, ?, ?, ?)";
        long id;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, transaction.getProduct().getId());
            statement.setLong(2, transaction.getAdmin().getId());
            statement.setString(3, transaction.getType().name());
            statement.setTimestamp(4, Timestamp.valueOf(transaction.getCreatedAt()));
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Header transaksi tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID transaksi baru tidak tersedia.");
                }
                id = keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan header transaksi.", exception);
        }
        detailRepository.insertAll(connection, id, transaction.getDetails());
        return id;
    }

    public Optional<StockTransaction> findById(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian transaksi.", exception);
        }
    }

    public Optional<StockTransaction> findById(Connection connection, long id) {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_TRANSACTION + " WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(connection, result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari transaksi berdasarkan ID.", exception);
        }
    }

    public List<StockTransaction> findAll() {
        try (Connection connection = ConnectionFactory.open()) {
            return findAll(connection);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi riwayat transaksi.", exception);
        }
    }

    public List<StockTransaction> findAll(Connection connection) {
        return findByFilter(connection, null, null, null, null);
    }

    public List<StockTransaction> findByFilter(TransactionType type, Long productId,
            LocalDateTime fromInclusive, LocalDateTime toExclusive) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByFilter(connection, type, productId, fromInclusive, toExclusive);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi filter transaksi.", exception);
        }
    }

    /**
     * Filter null berarti tidak dibatasi. Periode: mulai inklusif, akhir eksklusif.
     * Urutan riwayat terbaru dahulu, dengan ID sebagai pembanding waktu yang sama.
     */
    public List<StockTransaction> findByFilter(Connection connection, TransactionType type, Long productId,
            LocalDateTime fromInclusive, LocalDateTime toExclusive) {
        if (fromInclusive != null && toExclusive != null && !fromInclusive.isBefore(toExclusive)) {
            throw new ValidationException("Awal periode harus sebelum akhir periode.");
        }
        StringBuilder sql = new StringBuilder(SELECT_TRANSACTION).append(" WHERE 1 = 1");
        if (type != null) {
            sql.append(" AND type = ?");
        }
        if (productId != null) {
            sql.append(" AND product_id = ?");
        }
        if (fromInclusive != null) {
            sql.append(" AND created_at >= ?");
        }
        if (toExclusive != null) {
            sql.append(" AND created_at < ?");
        }
        sql.append(" ORDER BY created_at DESC, id DESC");
        List<HeaderRow> headers = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int index = 1;
            if (type != null) {
                statement.setString(index++, type.name());
            }
            if (productId != null) {
                statement.setLong(index++, productId);
            }
            if (fromInclusive != null) {
                statement.setTimestamp(index++, Timestamp.valueOf(fromInclusive));
            }
            if (toExclusive != null) {
                statement.setTimestamp(index, Timestamp.valueOf(toExclusive));
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    TransactionType rowType;
                    try {
                        rowType = TransactionType.valueOf(result.getString("type"));
                    } catch (IllegalArgumentException exception) {
                        throw new DataAccessException("Jenis transaksi database tidak dikenali.", exception);
                    }
                    headers.add(new HeaderRow(result.getLong("id"), result.getLong("product_id"),
                            result.getLong("admin_id"), rowType, result.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memfilter riwayat transaksi.", exception);
        }
        if (headers.isEmpty()) {
            return List.of();
        }
        java.util.Map<Long, FoodProduct> products = new java.util.HashMap<>();
        for (FoodProduct item : productRepository.findAll(connection)) {
            products.put(item.getId(), item);
        }
        java.util.Map<Long, Admin> admins = new java.util.HashMap<>();
        List<Long> ids = headers.stream().map(HeaderRow::id).toList();
        java.util.Map<Long, List<TransactionDetail>> detailsByTx = detailRepository.findByTransactionIds(connection, ids);
        List<StockTransaction> transactions = new ArrayList<>(headers.size());
        for (HeaderRow header : headers) {
            FoodProduct product = products.get(header.productId());
            if (product == null) {
                product = productRepository.findById(connection, header.productId())
                        .orElseThrow(() -> new DataAccessException("Produk transaksi tidak ditemukan."));
                products.put(header.productId(), product);
            }
            Admin admin = admins.get(header.adminId());
            if (admin == null) {
                admin = adminRepository.findById(connection, header.adminId())
                        .orElseThrow(() -> new DataAccessException("Admin transaksi tidak ditemukan."));
                admins.put(header.adminId(), admin);
            }
            StockTransaction transaction = new StockTransaction(header.id(), header.type(), product, admin, header.createdAt());
            for (TransactionDetail detail : detailsByTx.getOrDefault(header.id(), List.of())) {
                transaction.addDetail(detail);
            }
            transactions.add(transaction);
        }
        return transactions;
    }

    private record HeaderRow(long id, long productId, long adminId, TransactionType type, LocalDateTime createdAt) { }

    private StockTransaction mapRow(Connection connection, ResultSet result) throws SQLException {
        FoodProduct product = productRepository.findById(connection, result.getLong("product_id"))
                .orElseThrow(() -> new DataAccessException("Produk transaksi tidak ditemukan."));
        Admin admin = adminRepository.findById(connection, result.getLong("admin_id"))
                .orElseThrow(() -> new DataAccessException("Admin transaksi tidak ditemukan."));
        TransactionType type;
        try {
            type = TransactionType.valueOf(result.getString("type"));
        } catch (IllegalArgumentException exception) {
            throw new DataAccessException("Jenis transaksi database tidak dikenali.", exception);
        }
        StockTransaction transaction = new StockTransaction(result.getLong("id"), type,
                product, admin, result.getTimestamp("created_at").toLocalDateTime());
        for (TransactionDetail detail : detailRepository.findByTransactionId(connection, transaction.getId())) {
            transaction.addDetail(detail);
        }
        return transaction;
    }
}
