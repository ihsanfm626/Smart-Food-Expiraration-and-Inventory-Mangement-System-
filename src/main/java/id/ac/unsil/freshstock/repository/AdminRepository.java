package id.ac.unsil.freshstock.repository;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Admin;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

/**
 * Akses data admin; tidak melakukan login, hashing, atau pembuatan akun otomatis.
 * Method dengan Connection tidak menutup koneksi maupun melakukan commit/rollback.
 */
public class AdminRepository {

    /** Memeriksa keberadaan akun sebelum bootstrap administrator pertama. */
    public boolean existsAny(Connection connection) {
        String sql = "SELECT 1 FROM admins LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            return result.next();
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memeriksa keberadaan akun administrator.", exception);
        }
    }

    public Optional<Admin> findByUsername(String username) {
        try (Connection connection = ConnectionFactory.open()) {
            return findByUsername(connection, username);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian admin.", exception);
        }
    }

    public Optional<Admin> findByUsername(Connection connection, String username) {
        String sql = "SELECT id, username, password_hash FROM admins WHERE username = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari admin berdasarkan username.", exception);
        }
    }

    public Optional<Admin> findById(long id) {
        try (Connection connection = ConnectionFactory.open()) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi pencarian admin.", exception);
        }
    }

    public Optional<Admin> findById(Connection connection, long id) {
        String sql = "SELECT id, username, password_hash FROM admins WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapRow(result)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal mencari admin berdasarkan ID.", exception);
        }
    }

    public long insert(Admin admin) {
        try (Connection connection = ConnectionFactory.open()) {
            return insert(connection, admin);
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menutup koneksi penyimpanan admin.", exception);
        }
    }

    /**
     * Menyimpan hash yang sudah disiapkan pemanggil; tidak menerima password asli.
     * Mengembalikan ID database tanpa mengubah object Admin.
     */
    public long insert(Connection connection, Admin admin) {
        if (admin == null) {
            throw new ValidationException("Admin wajib diisi.");
        }
        String sql = "INSERT INTO admins (username, password_hash) VALUES (?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, admin.getUsername());
            statement.setString(2, admin.getPasswordHash());
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("Admin tidak berhasil disimpan.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("ID admin baru tidak tersedia.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal menyimpan admin.", exception);
        }
    }

    private Admin mapRow(ResultSet result) throws SQLException {
        return new Admin(result.getLong("id"), result.getString("username"),
                result.getString("password_hash"));
    }
}
