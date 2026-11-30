package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.FoodProduct;
import id.ac.unsil.freshstock.model.InventoryBatch;
import id.ac.unsil.freshstock.model.StorageType;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Akses persediaan batch tanpa menghitung diskon, status, atau kelayakan jual.
 * Operasi tulis/penguncian memerlukan transaksi milik pemanggil.
 * Repository tidak menutup, commit, atau rollback koneksi milik pemanggil.
 */
public class BatchRepository {

    private static final String SELECT_BATCH = "SELECT id, product_id, batch_code, expiry_date, "
            + "actual_storage, quantity, unit_cost FROM inventory_batches";

    private final ProductRepository productRepository = new ProductRepository();

    /**
     * Pemanggil memvalidasi stok masuk dan mengunci produk terlebih dahulu.
     * Generated ID dikembalikan tanpa mengubah object batch.
     */
    public long insert(Connection connection, InventoryBatch batch) {
        if (batch == null) {
            throw new ValidationException("Batch wajib diisi.");
        }
        requireTransaction(connection);
        String sql = "INSERT INTO inventory_batches (product_id, batch_code, expiry_date, "
                + "actual_storage, quantity, unit_cost) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, batch.getProduct().getId());
            statement.setString(2, batch.getBatchCode());
            statement.setDate(3, Date.valueOf(batch.getExpiryDate()));
            statement.setString(4, batch.getActualStorage().name());
            statement.setInt(5, batch.getQuantity());
            statement.setBigDecimal(6, batch.getUnitCost());
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Batch tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID batch baru tidak tersedia.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan batch.", exception);
        }
    }

    public Optional<InventoryBatch> findById(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian batch.", exception);
        }
    }

    public Optional<InventoryBatch> findById(Connection connection, long id) {
        return findOneById(connection, id, false);
    }

    /**
     * Untuk operasi stok: kunci produk terlebih dahulu, lalu baca ulang batch ini.
     */
    public Optional<InventoryBatch> findByIdForUpdate(Connection connection, long id) {
        requireTransaction(connection);
        return findOneById(connection, id, true);
    }

    public Optional<InventoryBatch> findByCode(long productId, String batchCode) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByCode(connection, productId, batchCode);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian kode batch.", exception);
        }
    }

    /**
     * Kode batch unik per produk, bukan unik untuk seluruh database.
     */
    public Optional<InventoryBatch> findByCode(Connection connection, long productId, String batchCode) {
        String sql = SELECT_BATCH + " WHERE product_id = ? AND batch_code = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, productId);
            statement.setString(2, batchCode);
            List<InventoryBatch> batches = readBatches(connection, statement);
            return batches.isEmpty() ? Optional.empty() : Optional.of(batches.getFirst());
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari kode batch per produk.", exception);
        }
    }

    public List<InventoryBatch> findAll() {
        try (Connection connection = ConnectionFactory.open()) {
            return findAll(connection);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi daftar batch.", exception);
        }
    }

    public List<InventoryBatch> findAll(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_BATCH + " ORDER BY id")) {
            return readBatches(connection, statement);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengambil seluruh batch.", exception);
        }
    }

    public List<InventoryBatch> findByProduct(long productId) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByProduct(connection, productId);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi daftar batch produk.", exception);
        }
    }

    public List<InventoryBatch> findByProduct(Connection connection, long productId) {
        return findProductBatches(connection, productId, " ORDER BY id");
    }

    /**
     * Mengunci batch dalam urutan ID. Pemanggil harus sudah mengunci produk.
     * Urutan FEFO dapat diterapkan di service setelah seluruh batch terkunci.
     */
    public List<InventoryBatch> findByProductForUpdate(Connection connection, long productId) {
        requireTransaction(connection);
        return findProductBatches(connection, productId, " ORDER BY id FOR UPDATE");
    }

    public List<InventoryBatch> findAvailableByProduct(long productId) {
        try (Connection connection = ConnectionFactory.open()) {
            return findAvailableByProduct(connection, productId);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi daftar stok tersedia.", exception);
        }
    }

    /**
     * Stok fisik positif, termasuk batch kedaluwarsa/karantina; belum tentu layak jual.
     */
    public List<InventoryBatch> findAvailableByProduct(Connection connection, long productId) {
        return findProductBatches(connection, productId, " AND quantity > 0 ORDER BY id");
    }

    public List<InventoryBatch> findFefoCandidates(long productId) {
        try (Connection connection = ConnectionFactory.open()) {
            return findFefoCandidates(connection, productId);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi kandidat FEFO.", exception);
        }
    }

    /**
     * Kandidat stok positif diurut expiry ASC, id ASC; kelayakan ditentukan model/service.
     */
    public List<InventoryBatch> findFefoCandidates(Connection connection, long productId) {
        return findProductBatches(connection, productId, " AND quantity > 0 ORDER BY expiry_date, id");
    }

    /**
     * Menyimpan saldo akhir setelah pemanggil mengunci produk dan batch serta
     * menghitung perubahan stok. Tidak menjalankan penjualan atau disposal.
     */
    public void updateQuantity(Connection connection, long batchId, int qty) {
        if (qty < 0) {
            throw new ValidationException("Jumlah stok tidak boleh negatif.");
        }
        requireTransaction(connection);
        String sql = "UPDATE inventory_batches SET quantity = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, qty);
            statement.setLong(2, batchId);
            if (statement.executeUpdate() == 0 && findById(connection, batchId).isEmpty()) {
                throw new DataAccessException("Batch yang akan diperbarui tidak ditemukan.");
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memperbarui jumlah stok batch.", exception);
        }
    }

    public long totalStockByProduct(long productId) {
        try (Connection connection = ConnectionFactory.open()) {
            return totalStockByProduct(connection, productId);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi perhitungan stok.", exception);
        }
    }

    /**
     * Total stok fisik semua batch. long mencegah luapan penjumlahan beberapa int.
     * Stok layak jual tetap dihitung service menggunakan model.
     */
    public long totalStockByProduct(Connection connection, long productId) {
        String sql = "SELECT COALESCE(SUM(quantity), 0) FROM inventory_batches WHERE product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, productId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new DataAccessException("Hasil perhitungan stok tidak tersedia.");
                }
                return result.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menghitung stok fisik produk.", exception);
        }
    }

    private Optional<InventoryBatch> findOneById(Connection connection, long id, boolean forUpdate) {
        String sql = SELECT_BATCH + " WHERE id = ?" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            List<InventoryBatch> batches = readBatches(connection, statement);
            return batches.isEmpty() ? Optional.empty() : Optional.of(batches.getFirst());
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari batch berdasarkan ID.", exception);
        }
    }

    private List<InventoryBatch> findProductBatches(Connection connection, long productId, String suffix) {
        // suffix hanya berasal dari konstanta internal; input pengguna tetap melalui parameter.
        try (PreparedStatement statement = connection.prepareStatement(SELECT_BATCH + " WHERE product_id = ?" + suffix)) {
            statement.setLong(1, productId);
            return readBatches(connection, statement);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengambil batch berdasarkan produk.", exception);
        }
    }

    private List<InventoryBatch> readBatches(Connection connection, PreparedStatement statement) throws SQLException {
        List<InventoryBatch> batches = new ArrayList<>();
        Map<Long, FoodProduct> products = new HashMap<>();
        try (ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                long productId = result.getLong("product_id");
                FoodProduct product = products.get(productId);
                if (product == null) {
                    product = productRepository.findById(connection, productId)
                            .orElseThrow(() -> new DataAccessException("Produk batch tidak ditemukan."));
                    products.put(productId, product);
                }
                batches.add(mapRow(result, product));
            }
        }
        return batches;
    }

    private InventoryBatch mapRow(ResultSet result, FoodProduct product) throws SQLException {
        StorageType storage;
        try {
            storage = StorageType.valueOf(result.getString("actual_storage"));
        } catch (IllegalArgumentException exception) {
            throw new DataAccessException("Kondisi penyimpanan batch tidak dikenali.", exception);
        }
        return new InventoryBatch(result.getLong("id"), product, result.getString("batch_code"),
                result.getDate("expiry_date").toLocalDate(), storage,
                result.getInt("quantity"), result.getBigDecimal("unit_cost"));
    }

    private static void requireTransaction(Connection connection) {
        try {
            if (connection.isClosed()) {
                throw new SQLException("Koneksi database sudah ditutup.", "08003");
            }
            if (connection.getAutoCommit()) {
                throw new ValidationException("Operasi stok/penguncian memerlukan autocommit=false.");
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memeriksa koneksi transaksi batch.", exception);
        }
    }
}
