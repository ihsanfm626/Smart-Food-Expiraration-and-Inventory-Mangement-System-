package id.ac.unsil.freshstock.repository;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Fixture pengujian; nilai password/hash maupun isi tabel tidak dicetak. */
final class RepositoryTestSupport {

    private RepositoryTestSupport() {
    }

    static String uniqueName() {
        return "FS_TEST_" + UUID.randomUUID().toString().replace("-", "");
    }

    static String passwordHash() throws Exception {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        char[] password = UUID.randomUUID().toString().toCharArray();
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600000, 256);
        try {
            byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return "PBKDF2WithHmacSHA256$600000$" + Base64.getEncoder().encodeToString(salt)
                    + "$" + Base64.getEncoder().encodeToString(hash);
        } finally {
            spec.clearPassword();
            Arrays.fill(password, '\0');
        }
    }

    /** Membandingkan isi baris, bukan penghitung AUTO_INCREMENT yang tidak di-rollback MySQL. */
    static Map<String, String> snapshot(Connection connection) throws Exception {
        Map<String, String> snapshots = new TreeMap<>();
        for (String table : List.of("admins", "categories", "products", "inventory_batches",
                "stock_transactions", "transaction_details")) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Nama tabel berasal dari daftar tetap, bukan input pengguna.
            try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM " + table + " ORDER BY id");
                    ResultSet result = statement.executeQuery()) {
                int columns = result.getMetaData().getColumnCount();
                while (result.next()) {
                    for (int column = 1; column <= columns; column++) {
                        byte[] value = result.getBytes(column);
                        digest.update(ByteBuffer.allocate(4).putInt(value == null ? -1 : value.length).array());
                        if (value != null) { digest.update(value); }
                    }
                }
            }
            snapshots.put(table, HexFormat.of().formatHex(digest.digest()));
        }
        return snapshots;
    }
}
