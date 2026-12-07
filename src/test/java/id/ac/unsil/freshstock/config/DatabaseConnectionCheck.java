package id.ac.unsil.freshstock.config;

import id.ac.unsil.freshstock.exception.DataAccessException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

/**
 * Pemeriksaan koneksi manual: buka file ini di NetBeans dan pilih Run File.
 * Tidak dijalankan otomatis oleh pengujian unit Maven.
 */
public final class DatabaseConnectionCheck {

    private static final Set<String> REQUIRED_TABLES = Set.of(
            "admins", "categories", "products", "inventory_batches",
            "stock_transactions", "transaction_details");

    private DatabaseConnectionCheck() {
    }

    public static void main(String[] args) {
        try {
            checkConnection();
            System.out.println("BERHASIL: terhubung ke freshstock_pbo; keenam tabel tersedia.");
        } catch (DataAccessException | SQLException exception) {
            System.err.println("GAGAL: koneksi atau pemeriksaan skema freshstock_pbo belum berhasil.");
            // Pesan driver/URL/password tidak dicetak ke output.
            if (exception instanceof SQLException sqlException) {
                printSqlStatus(sqlException);
            } else if (exception.getCause() instanceof SQLException sqlException) {
                printSqlStatus(sqlException);
            } else {
                System.err.println(exception.getMessage());
            }
            System.exit(1);
        }
    }

    /**
     * Hanya membaca nama database dan metadata tabel; tidak membaca isi tabel.
     */
    public static void checkConnection() throws SQLException {
        try (Connection connection = ConnectionFactory.open()) {
            connection.setReadOnly(true);
            try (PreparedStatement statement = connection.prepareStatement("SELECT DATABASE()");
                    ResultSet result = statement.executeQuery()) {
                if (!result.next() || !"freshstock_pbo".equals(result.getString(1))) {
                    throw new DataAccessException("Database aktif bukan freshstock_pbo.");
                }
            }

            String sql = "SELECT TABLE_NAME FROM information_schema.TABLES "
                    + "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE'";
            Set<String> foundTables = new HashSet<>();
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, "freshstock_pbo");
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        foundTables.add(result.getString(1));
                    }
                }
            }
            if (!foundTables.containsAll(REQUIRED_TABLES)) {
                Set<String> missingTables = new HashSet<>(REQUIRED_TABLES);
                missingTables.removeAll(foundTables);
                throw new DataAccessException("Tabel wajib belum lengkap: " + missingTables);
            }
        }
    }

    private static void printSqlStatus(SQLException exception) {
        System.err.println("SQLState: " + exception.getSQLState()
                + "; kode error: " + exception.getErrorCode());
    }
}
