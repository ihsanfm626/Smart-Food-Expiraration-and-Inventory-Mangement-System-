package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.ValidationException;

/**
 * Data admin dengan password hash, tanpa menyimpan password asli.
 */
public class Admin {

    private final long id;
    private final String username;
    private final String passwordHash;

    public Admin(String username, String passwordHash) {
        this(0, username, passwordHash);
    }

    /**
     * Membuat admin; passwordHash harus sudah dihasilkan oleh proses hashing.
     * Nilai id 0 menandakan data belum tersimpan.
     */
    public Admin(long id, String username, String passwordHash) {
        if (id < 0) {
            throw new ValidationException("ID admin tidak boleh negatif.");
        }
        if (username == null || username.isBlank()) {
            throw new ValidationException("Username wajib diisi.");
        }
        String normalizedUsername = username.strip();
        if (normalizedUsername.length() > 50) {
            throw new ValidationException("Username maksimal 50 karakter.");
        }
        if (passwordHash == null || passwordHash.isBlank()) {
            throw new ValidationException("Password hash wajib diisi.");
        }
        if (passwordHash.length() > 255) {
            throw new ValidationException("Password hash maksimal 255 karakter.");
        }

        this.id = id;
        this.username = normalizedUsername;
        this.passwordHash = passwordHash;
    }

    public long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    /**
     * Digunakan untuk penyimpanan dan verifikasi autentikasi, bukan tampilan atau log.
     */
    public String getPasswordHash() {
        return passwordHash;
    }
}
