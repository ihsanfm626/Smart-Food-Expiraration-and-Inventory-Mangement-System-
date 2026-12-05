package id.ac.unsil.freshstock.config;

import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Menjalankan satu unit pekerjaan dalam koneksi dan transaksi JDBC yang sama.
 */
public final class JdbcTransaction {

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    private final ConnectionProvider connectionProvider;

    public JdbcTransaction() {
        this(ConnectionFactory::open);
    }

    // Memungkinkan pengujian kegagalan commit/rollback tanpa server database.
    JdbcTransaction(ConnectionProvider connectionProvider) {
        this.connectionProvider = Objects.requireNonNull(connectionProvider);
    }

    /**
     * Callback tidak boleh commit, rollback, menutup koneksi, atau mengubah autocommit.
     * RuntimeException/Error dipertahankan; SQLException dibungkus beserta penyebabnya.
     * Bila penutupan gagal sesudah commit, commit yang sudah selesai tidak dapat dibatalkan.
     */
    public <T> T execute(Work<T> work) {
        Objects.requireNonNull(work, "Pekerjaan transaksi wajib diisi.");
        boolean committed = false;
        try (Connection connection = connectionProvider.open()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                committed = true;
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException | RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException exception) {
            if (committed) {
                throw new DataAccessException(
                        "Transaksi sudah tersimpan (commit), tetapi penutupan koneksi database gagal.",
                        exception, true);
            }
            throw new DataAccessException("Gagal membuka, menyelesaikan, atau menutup transaksi JDBC.", exception);
        }
    }

    /**
     * Prasyarat operasi tulis repository stok; tidak mengubah koneksi pemanggil.
     */
    public static void requireActive(Connection connection) {
        if (connection == null) {
            throw new ValidationException("Koneksi transaksi wajib diisi.");
        }
        try {
            if (connection.isClosed()) {
                throw new SQLException("Koneksi database sudah ditutup.", "08003");
            }
            if (connection.getAutoCommit()) {
                throw new ValidationException("Operasi tulis memerlukan autocommit=false.");
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Gagal memeriksa koneksi transaksi.", exception);
        }
    }
}
