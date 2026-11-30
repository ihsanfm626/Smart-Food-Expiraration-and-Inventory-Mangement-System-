package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * CRUD kategori dengan PreparedStatement dan mapping ke model Category.
 * Method dengan Connection menyerahkan kepemilikan transaksi kepada pemanggil.
 */
public class CategoryRepository {

    public long insert(Category category) {
        try (Connection connection = ConnectionFactory.open()) {
            return insert(connection, category);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penyimpanan kategori.", exception);
        }
    }

    public long insert(Connection connection, Category category) {
        if (category == null) {
            throw new ValidationException("Kategori wajib diisi.");
        }
        String sql = "INSERT INTO categories (name) VALUES (?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, category.getName());
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Kategori tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID kategori baru tidak tersedia.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan kategori.", exception);
        }
    }

    public Optional<Category> findById(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian kategori.", exception);
        }
    }

    public Optional<Category> findById(Connection connection, long id) {
        String sql = "SELECT id, name FROM categories WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari kategori berdasarkan ID.", exception);
        }
    }

    public Optional<Category> findByName(String name) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByName(connection, name);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian kategori.", exception);
        }
    }

    /**
     * Pencarian nama persis mengikuti collation MySQL, bukan pencarian sebagian.
     */
    public Optional<Category> findByName(Connection connection, String name) {
        String sql = "SELECT id, name FROM categories WHERE name = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari kategori berdasarkan nama.", exception);
        }
    }

    public List<Category> findAll() {
        try (Connection connection = ConnectionFactory.open()) {
            return findAll(connection);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi daftar kategori.", exception);
        }
    }

    public List<Category> findAll(Connection connection) {
        String sql = "SELECT id, name FROM categories ORDER BY name, id";
        List<Category> categories = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                categories.add(mapRow(result));
            }
            return categories;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengambil daftar kategori.", exception);
        }
    }

    public boolean update(Category category) {
        try (Connection connection = ConnectionFactory.open()) {
            return update(connection, category);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi perubahan kategori.", exception);
        }
    }

    /**
     * Mengembalikan false bila ID kategori tidak ditemukan.
     */
    public boolean update(Connection connection, Category category) {
        if (category == null || category.getId() <= 0) {
            throw new ValidationException("Kategori tersimpan dengan ID positif wajib diisi.");
        }
        String sql = "UPDATE categories SET name = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, category.getName());
            statement.setLong(2, category.getId());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mengubah kategori.", exception);
        }
    }

    public boolean deleteUnused(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return deleteUnused(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penghapusan kategori.", exception);
        }
    }

    /**
     * Mengembalikan false bila kategori tidak ada atau sudah digunakan produk.
     * Foreign key ON DELETE RESTRICT tetap menjadi perlindungan terakhir.
     */
    public boolean deleteUnused(Connection connection, long id) {
        String sql = "DELETE FROM categories WHERE id = ? "
                + "AND NOT EXISTS (SELECT 1 FROM products WHERE category_id = ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.setLong(2, id);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menghapus kategori yang belum digunakan.", exception);
        }
    }

    private Category mapRow(ResultSet result) throws SQLException {
        return new Category(result.getLong("id"), result.getString("name"));
    }
}
