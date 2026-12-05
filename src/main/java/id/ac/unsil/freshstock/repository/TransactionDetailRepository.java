package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.InventoryBatch;
import id.ac.unsil.freshstock.model.TransactionDetail;
import id.ac.unsil.freshstock.model.TransactionType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Penyimpanan dan pembacaan snapshot detail; tidak menghitung ulang harga/diskon.
 * Operasi tulis menggunakan transaksi pemanggil tanpa commit/rollback/close.
 */
public class TransactionDetailRepository {

    private final BatchRepository batchRepository = new BatchRepository();

    public long insert(Connection connection, long transactionId, TransactionDetail detail) {
        JdbcTransaction.requireActive(connection);
        if (detail == null) {
            throw new ValidationException("Detail transaksi wajib diisi.");
        }
        validateRelation(connection, transactionId, detail);
        String sql = "INSERT INTO transaction_details (transaction_id, batch_id, quantity, "
                + "unit_cost, unit_sale_price, discount_percent) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, transactionId);
            statement.setLong(2, detail.getBatch().getId());
            statement.setInt(3, detail.getQuantity());
            statement.setBigDecimal(4, detail.getUnitCost());
            statement.setBigDecimal(5, detail.getUnitSalePrice());
            statement.setInt(6, detail.getDiscountPercent());
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Detail transaksi tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID detail transaksi tidak tersedia.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan detail transaksi.", exception);
        }
    }

    /**
     * Mengembalikan ID sesuai urutan detail. Kegagalan harus di-rollback pemanggil.
     */
    public List<Long> insertAll(Connection connection, long transactionId, List<TransactionDetail> details) {
        JdbcTransaction.requireActive(connection);
        if (details == null || details.stream().anyMatch(detail -> detail == null)) {
            throw new ValidationException("Daftar detail tidak boleh null atau berisi null.");
        }
        List<Long> ids = new ArrayList<>();
        for (TransactionDetail detail : List.copyOf(details)) {
            ids.add(insert(connection, transactionId, detail));
        }
        return ids;
    }

    public List<TransactionDetail> findByTransactionId(long transactionId) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByTransactionId(connection, transactionId);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi detail transaksi.", exception);
        }
    }

    public List<TransactionDetail> findByTransactionId(Connection connection, long transactionId) {
        return findByTransactionIds(connection, List.of(transactionId)).getOrDefault(transactionId, List.of());
    }

    /** Memuat detail banyak transaksi sekaligus untuk menghindari query N+1 pada riwayat. */
    Map<Long, List<TransactionDetail>> findByTransactionIds(Connection connection, List<Long> transactionIds) {
        Map<Long, List<TransactionDetail>> grouped = new HashMap<>();
        if (transactionIds == null || transactionIds.isEmpty()) {
            return grouped;
        }
        Map<Long, InventoryBatch> batches = new HashMap<>();
        for (InventoryBatch batch : batchRepository.findAll(connection)) {
            batches.put(batch.getId(), batch);
        }
        for (int start = 0; start < transactionIds.size(); start += 500) {
            List<Long> chunk = transactionIds.subList(start, Math.min(transactionIds.size(), start + 500));
            String placeholders = String.join(", ", java.util.Collections.nCopies(chunk.size(), "?"));
            String sql = "SELECT id, transaction_id, batch_id, quantity, unit_cost, unit_sale_price, discount_percent "
                    + "FROM transaction_details WHERE transaction_id IN (" + placeholders + ") ORDER BY transaction_id, id";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int index = 0; index < chunk.size(); index++) {
                    statement.setLong(index + 1, chunk.get(index));
                }
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        long txId = result.getLong("transaction_id");
                        long batchId = result.getLong("batch_id");
                        InventoryBatch batch = batches.get(batchId);
                        if (batch == null) {
                            batch = batchRepository.findById(connection, batchId)
                                    .orElseThrow(() -> new DataAccessException("Batch detail transaksi tidak ditemukan."));
                            batches.put(batchId, batch);
                        }
                        grouped.computeIfAbsent(txId, ignored -> new ArrayList<>()).add(mapRow(result, batch));
                    }
                }
            } catch (SQLException exception) {
                throw new DataAccessException("Gagal mengambil detail transaksi.", exception);
            }
        }
        return grouped;
    }

    private TransactionDetail mapRow(ResultSet result, InventoryBatch batch) throws SQLException {
        return new TransactionDetail(result.getLong("id"), batch, result.getInt("quantity"),
                result.getBigDecimal("unit_cost"), result.getBigDecimal("unit_sale_price"),
                result.getInt("discount_percent"));
    }

    private void validateRelation(Connection connection, long transactionId, TransactionDetail detail) {
        // Baca relasi asli database; jangan percaya ID produk pada object batch saja.
        String sql = "SELECT t.product_id, t.type, b.product_id AS batch_product_id "
                + "FROM stock_transactions t CROSS JOIN inventory_batches b WHERE t.id = ? AND b.id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, transactionId);
            statement.setLong(2, detail.getBatch().getId());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new DataAccessException("Header transaksi atau batch belum tersimpan.");
                }
                if (result.getLong("product_id") != result.getLong("batch_product_id")) {
                    throw new ValidationException("Produk batch harus sama dengan produk transaksi.");
                }
                if (!TransactionType.SALE.name().equals(result.getString("type"))
                        && (detail.getUnitSalePrice().signum() != 0 || detail.getDiscountPercent() != 0)) {
                    throw new ValidationException("Detail IN/DISPOSAL harus memiliki harga jual dan diskon nol.");
                }
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memeriksa relasi detail transaksi.", exception);
        }
    }
}
