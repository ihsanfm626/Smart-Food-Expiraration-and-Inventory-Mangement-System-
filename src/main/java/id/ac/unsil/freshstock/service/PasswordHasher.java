package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Hash password berformat algorithm$iterations$saltBase64$hashBase64. */
public final class PasswordHasher {

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private final SecureRandom random = new SecureRandom();

    /** Tidak menyimpan atau mengubah array password milik pemanggil. */
    public String hash(char[] password) {
        if (isBlank(password)) {
            throw new ValidationException("Password wajib diisi.");
        }
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] derived = derive(password, salt);
        try {
            return ALGORITHM + "$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt)
                    + "$" + Base64.getEncoder().encodeToString(derived);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /** Format/parameter yang tidak didukung ditolak, tanpa mencetak hash. */
    public boolean verify(char[] password, String storedHash) {
        if (isBlank(password) || storedHash == null || storedHash.length() > 255) {
            return false;
        }
        String[] parts = storedHash.split("\\$", -1);
        if (parts.length != 4 || !ALGORITHM.equals(parts[0])) {
            return false;
        }
        byte[] salt;
        byte[] expected;
        try {
            // Batasi biaya komputasi pada parameter yang dipakai aplikasi ini.
            if (Integer.parseInt(parts[1]) != ITERATIONS) {
                return false;
            }
            salt = Base64.getDecoder().decode(parts[2]);
            expected = Base64.getDecoder().decode(parts[3]);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (salt.length != SALT_BYTES || expected.length != KEY_BITS / 8) {
            return false;
        }
        byte[] actual = derive(password, salt);
        try {
            return MessageDigest.isEqual(expected, actual);
        } finally {
            Arrays.fill(expected, (byte) 0);
            Arrays.fill(actual, (byte) 0);
        }
    }

    private byte[] derive(char[] password, byte[] salt) {
        PBEKeySpec specification = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(specification).getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Algoritma hashing password tidak tersedia.", exception);
        } finally {
            specification.clearPassword();
        }
    }

    private static boolean isBlank(char[] password) {
        if (password == null || password.length == 0) {
            return true;
        }
        for (char character : password) {
            if (!Character.isWhitespace(character)) {
                return false;
            }
        }
        return true;
    }
}
