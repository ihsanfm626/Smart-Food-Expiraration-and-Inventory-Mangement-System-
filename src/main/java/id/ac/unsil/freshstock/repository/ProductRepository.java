package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import id.ac.unsil.freshstock.model.FoodProduct;
import id.ac.unsil.freshstock.model.FoodType;
import id.ac.unsil.freshstock.model.FreshFood;
import id.ac.unsil.freshstock.model.PackagedFood;
import id.ac.unsil.freshstock.model.StorageType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Akses data produk dan kategori dengan mapping ke turunan FoodProduct.
 * Method dengan Connection tidak menutup atau melakukan commit/rollback koneksi.
 */
public class ProductRepository {

    private static final String SELECT_PRODUCT = "SELECT p.id, p.sku, p.name, p.category_id, "
            + "p.type, p.selling_price, p.min_stock, p.target_stock, p.required_storage, p.active, "
            + "c.name AS category_name FROM products p JOIN categories c ON c.id = p.category_id";

    public long insert(FoodProduct product) {
        try (Connection connection = ConnectionFactory.open()) {
            return insert(connection, product);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penyimpanan produk.", exception);
        }
    }

    /**
     * Mengembalikan generated ID tanpa mengubah object produk.
     */
    public long insert(Connection connection, FoodProduct product) {
        validateProduct(product, false);
        String sql = "INSERT INTO products (sku, name, category_id, type, selling_price, "
                + "min_stock, target_stock, required_storage, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindProduct(statement, product);
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Produk tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID produk baru tidak tersedia.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan produk.", exception);
        }
    }

    public Optional<FoodProduct> findById(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian produk.", exception);
        }
    }

    public Optional<FoodProduct> findById(Connection connection, long id) {
        return findOneById(connection, id, false);
    }

    /**
     * Mengunci baris produk sampai transaksi pemanggil selesai.
     * Wajib menggunakan koneksi dengan autocommit=false.
     */
    public Optional<FoodProduct> findByIdForUpdate(Connection connection, long id) {
        try {
            if (connection.isClosed()) {
                throw new SQLException("Koneksi database sudah ditutup.", "08003");
            }
            if (connection.getAutoCommit()) {
                throw new ValidationException("Penguncian produk memerlukan autocommit=false.");
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memeriksa koneksi penguncian produk.", exception);
        }
        return findOneById(connection, id, true);
    }

    public Optional<FoodProduct> findBySku(String sku) {
        try (Connection connection = ConnectionFactory.open()) {
            return findBySku(connection, sku);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian produk.", exception);
        }
    }

    public Optional<FoodProduct> findBySku(Connection connection, String sku) {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PRODUCT + " WHERE p.sku = ?")) {
            statement.setString(1, sku);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari produk berdasarkan SKU.", exception);
        }
    }

    public List<FoodProduct> findAll() {
        try (Connection connection = ConnectionFactory.open()) {
            return findAll(connection);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi daftar produk.", exception);
        }
    }

    public List<FoodProduct> findAll(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PRODUCT + " ORDER BY p.name, p.id")) {
            return readProducts(statement);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengambil daftar produk.", exception);
        }
    }

    public List<FoodProduct> search(String keyword) {
        try (Connection connection = ConnectionFactory.open()) {
            return search(connection, keyword);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian produk.", exception);
        }
    }

    /**
     * Mencari sebagian SKU, nama produk, atau nama kategori sebagai teks literal.
     * Kata kunci kosong menampilkan semua produk, termasuk yang nonaktif.
     */
    public List<FoodProduct> search(Connection connection, String keyword) {
        if (keyword == null) {
            throw new ValidationException("Kata kunci pencarian tidak boleh null.");
        }
        String pattern = "%" + keyword.strip().replace("!", "!!")
                .replace("%", "!%").replace("_", "!_") + "%";
        String sql = SELECT_PRODUCT + " WHERE p.sku LIKE ? ESCAPE '!' "
                + "OR p.name LIKE ? ESCAPE '!' OR c.name LIKE ? ESCAPE '!' ORDER BY p.name, p.id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            statement.setString(3, pattern);
            return readProducts(statement);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari produk.", exception);
        }
    }

    public boolean update(FoodProduct product) {
        try (Connection connection = ConnectionFactory.open()) {
            return update(connection, product);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi perubahan produk.", exception);
        }
    }

    /**
     * False bila ID tidak ada atau perubahan ditolak aturan BR11.
     * SKU, tipe, dan syarat simpan hanya dapat berubah sebelum batch pertama.
     */
    public boolean update(Connection connection, FoodProduct product) {
        validateProduct(product, true);
        String sql = "UPDATE products SET sku = ?, name = ?, category_id = ?, type = ?, "
                + "selling_price = ?, min_stock = ?, target_stock = ?, required_storage = ?, active = ? "
                + "WHERE id = ? AND (NOT EXISTS (SELECT 1 FROM inventory_batches WHERE product_id = ?) "
                + "OR (BINARY sku = BINARY ? AND type = ? AND required_storage = ?)) "
                + "AND (? = TRUE OR NOT EXISTS "
                + "(SELECT 1 FROM inventory_batches WHERE product_id = ? AND quantity > 0))";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindProduct(statement, product);
            statement.setLong(10, product.getId());
            statement.setLong(11, product.getId());
            statement.setString(12, product.getSku());
            statement.setString(13, product.getType().name());
            statement.setString(14, product.getRequiredStorage().name());
            statement.setBoolean(15, product.isActive());
            statement.setLong(16, product.getId());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengubah produk.", exception);
        }
    }

    public boolean deleteUnused(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return deleteUnused(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penghapusan produk.", exception);
        }
    }

    /**
     * Hanya menghapus produk yang belum memiliki batch maupun transaksi.
     */
    public boolean deleteUnused(Connection connection, long id) {
        String sql = "DELETE FROM products WHERE id = ? "
                + "AND NOT EXISTS (SELECT 1 FROM inventory_batches WHERE product_id = ?) "
                + "AND NOT EXISTS (SELECT 1 FROM stock_transactions WHERE product_id = ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.setLong(2, id);
            statement.setLong(3, id);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menghapus produk yang belum digunakan.", exception);
        }
    }

    public boolean deactivate(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return deactivate(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penonaktifan produk.", exception);
        }
    }

    /**
     * False bila produk tidak ada atau masih memiliki stok fisik.
     */
    public boolean deactivate(Connection connection, long id) {
        String sql = "UPDATE products SET active = FALSE WHERE id = ? "
                + "AND NOT EXISTS (SELECT 1 FROM inventory_batches WHERE product_id = ? AND quantity > 0)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.setLong(2, id);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menonaktifkan produk.", exception);
        }
    }

    private Optional<FoodProduct> findOneById(Connection connection, long id, boolean forUpdate) {
        String sql = SELECT_PRODUCT + " WHERE p.id = ?" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari produk berdasarkan ID.", exception);
        }
    }

    private List<FoodProduct> readProducts(PreparedStatement statement) throws SQLException {
        List<FoodProduct> products = new ArrayList<>();
        try (ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                products.add(mapRow(result));
            }
        }
        return products;
    }

    private void bindProduct(PreparedStatement statement, FoodProduct product) throws SQLException {
        statement.setString(1, product.getSku());
        statement.setString(2, product.getName());
        statement.setLong(3, product.getCategory().getId());
        statement.setString(4, product.getType().name());
        statement.setBigDecimal(5, product.getSellingPrice());
        statement.setInt(6, product.getMinStock());
        statement.setInt(7, product.getTargetStock());
        statement.setString(8, product.getRequiredStorage().name());
        statement.setBoolean(9, product.isActive());
    }

    private FoodProduct mapRow(ResultSet result) throws SQLException {
        long id = result.getLong("id");
        String sku = result.getString("sku");
        String name = result.getString("name");
        Category category = new Category(result.getLong("category_id"), result.getString("category_name"));
        BigDecimal sellingPrice = result.getBigDecimal("selling_price");
        int minStock = result.getInt("min_stock");
        int targetStock = result.getInt("target_stock");
        boolean active = result.getBoolean("active");
        try {
            StorageType storage = StorageType.valueOf(result.getString("required_storage"));
            return switch (FoodType.valueOf(result.getString("type"))) {
                case FRESH -> new FreshFood(id, sku, name, category, sellingPrice,
                        minStock, targetStock, storage, active);
                case PACKAGED -> new PackagedFood(id, sku, name, category, sellingPrice,
                        minStock, targetStock, storage, active);
            };
        } catch (IllegalArgumentException exception) {
            throw new DataAccessException("Nilai enum produk pada database tidak dikenali.", exception);
        }
    }

    private static void validateProduct(FoodProduct product, boolean requireId) {
        if (product == null || (requireId && product.getId() <= 0)) {
            throw new ValidationException("Produk wajib diisi; perubahan memerlukan ID positif.");
        }
    }
}
