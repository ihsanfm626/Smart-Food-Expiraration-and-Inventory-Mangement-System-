package id.ac.unsil.freshstock.config;

import id.ac.unsil.freshstock.exception.DataAccessException;
import java.net.URI;
import java.net.URISyntaxException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Membuka koneksi baru ke freshstock_pbo menggunakan konfigurasi lingkungan.
 */
public final class ConnectionFactory {

    private static final String DEFAULT_URL = "jdbc:mysql://localhost:3306/freshstock_pbo";

    private ConnectionFactory() {
    }

    /**
     * Membaca FRESHSTOCK_DB_URL, FRESHSTOCK_DB_USER, dan FRESHSTOCK_DB_PASSWORD.
     * Default lokal: localhost:3306/freshstock_pbo, root, tanpa password.
     * Pemanggil wajib menutup koneksi, sebaiknya menggunakan try-with-resources.
     */
    public static Connection open() {
        String url = environmentOrDefault("FRESHSTOCK_DB_URL", DEFAULT_URL).strip();
        String username = environmentOrDefault("FRESHSTOCK_DB_USER", "root").strip();
        String password = environmentOrDefault("FRESHSTOCK_DB_PASSWORD", "");
        validateUrl(url);
        if (username.isBlank()) {
            throw new DataAccessException("FRESHSTOCK_DB_USER tidak boleh kosong.");
        }

        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "10000");

        try {
            // JDBC otomatis memuat MySQL Connector/J dari classpath Maven.
            return DriverManager.getConnection(url, properties);
        } catch (SQLException exception) {
            throw new DataAccessException(
                    "Koneksi ke freshstock_pbo gagal. Periksa MySQL, driver, dan konfigurasi lingkungan.",
                    exception);
        }
    }

    private static String environmentOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null ? defaultValue : value;
    }

    private static void validateUrl(String url) {
        if (!url.startsWith("jdbc:mysql://")) {
            throw new DataAccessException("FRESHSTOCK_DB_URL harus berupa URL JDBC MySQL.");
        }
        try {
            URI address = new URI(url.substring("jdbc:".length()));
            if (address.getHost() == null || !"/freshstock_pbo".equals(address.getRawPath())
                    || address.getRawUserInfo() != null || address.getRawFragment() != null) {
                throw new DataAccessException(
                        "URL harus menunjuk freshstock_pbo; kredensial harus melalui variabel lingkungan terpisah.");
            }
        } catch (URISyntaxException exception) {
            // Jangan menampilkan URL karena konfigurasi lokal mungkin berisi rahasia.
            throw new DataAccessException("Format FRESHSTOCK_DB_URL tidak valid.");
        }
    }
}
