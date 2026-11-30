package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Admin;
import id.ac.unsil.freshstock.repository.AdminRepository;
import java.sql.Connection;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/** Autentikasi lokal dan bootstrap eksplisit; tidak membuat akun dalam constructor. */
public class AuthService {

    private final AdminRepository adminRepository;
    private final PasswordHasher passwordHasher;
    private final Supplier<String> initialPassword;

    public AuthService() {
        this(new AdminRepository(), new PasswordHasher());
    }

    public AuthService(AdminRepository adminRepository, PasswordHasher passwordHasher) {
        this(adminRepository, passwordHasher, () -> System.getenv("FRESHSTOCK_ADMIN_PASSWORD"));
    }

    // Supplier memungkinkan pengujian environment tanpa kredensial atau database nyata.
    AuthService(AdminRepository adminRepository, PasswordHasher passwordHasher, Supplier<String> initialPassword) {
        this.adminRepository = Objects.requireNonNull(adminRepository);
        this.passwordHasher = Objects.requireNonNull(passwordHasher);
        this.initialPassword = Objects.requireNonNull(initialPassword);
    }

    /**
     * Input kosong/tidak valid melempar ValidationException.
     * Username tidak ditemukan dan password salah sama-sama menghasilkan Optional.empty().
     * Kegagalan database tetap diteruskan sebagai DataAccessException.
     */
    public Optional<Admin> login(String username, String password) {
        if (username == null || username.isBlank()) {
            throw new ValidationException("Username wajib diisi.");
        }
        String normalizedUsername = username.strip();
        if (normalizedUsername.length() > 50) {
            throw new ValidationException("Username maksimal 50 karakter.");
        }
        if (password == null || password.isBlank()) {
            throw new ValidationException("Password wajib diisi.");
        }
        char[] characters = password.toCharArray();
        try {
            Optional<Admin> admin = adminRepository.findByUsername(normalizedUsername);
            return admin.filter(value -> passwordHasher.verify(characters, value.getPasswordHash()));
        } finally {
            Arrays.fill(characters, '\0');
        }
    }

    /**
     * Bootstrap yang harus dipanggil secara eksplisit. True bila akun pertama dibuat.
     * Password dibaca hanya ketika belum ada akun; tidak ada password default/reset.
     */
    public boolean initializeAdmin() {
        return new JdbcTransaction().execute(this::initializeAdmin);
    }

    /** Varian untuk transaksi pemanggil; tidak commit/rollback/close koneksi tersebut. */
    public boolean initializeAdmin(Connection connection) {
        JdbcTransaction.requireActive(connection);
        if (adminRepository.existsAny(connection)) {
            return false;
        }
        String password = initialPassword.get();
        if (password == null || password.isBlank()) {
            throw new ValidationException("FRESHSTOCK_ADMIN_PASSWORD wajib diisi untuk akun administrator pertama.");
        }
        char[] characters = password.toCharArray();
        try {
            String hash = passwordHasher.hash(characters);
            adminRepository.insert(connection, new Admin("admin", hash));
            return true;
        } finally {
            Arrays.fill(characters, '\0');
        }
    }
}
