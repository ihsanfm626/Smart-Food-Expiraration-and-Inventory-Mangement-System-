package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Admin;
import id.ac.unsil.freshstock.repository.AdminRepository;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AuthServiceTest {

    private static String fixturePassword;
    private static String fixtureHash;
    private final MemoryAdminRepository repository = new MemoryAdminRepository();
    private final PasswordHasher hasher = new PasswordHasher();

    @BeforeAll
    static void prepareSyntheticPasswordHash() {
        fixturePassword = UUID.randomUUID().toString();
        fixtureHash = new PasswordHasher().hash(fixturePassword.toCharArray());
    }

    @Test
    void logsInCorrectCredentialsUsingRepository() {
        repository.stored = new Admin(7, "admin", fixtureHash);
        Admin admin = new AuthService(repository, hasher).login(" admin ", fixturePassword).orElseThrow();
        assertEquals(7, admin.getId());
        assertEquals("admin", repository.lastUsername);
        assertEquals(0, repository.insertCalls);
    }

    @Test
    void wrongPasswordReturnsEmpty() {
        repository.stored = new Admin(7, "admin", fixtureHash);
        assertTrue(new AuthService(repository, hasher).login("admin", UUID.randomUUID().toString()).isEmpty());
    }

    @Test
    void unknownUsernameReturnsEmpty() {
        repository.stored = new Admin(7, "admin", fixtureHash);
        assertTrue(new AuthService(repository, hasher).login("unknown", fixturePassword).isEmpty());
        assertTrue(new AuthService(repository, hasher).login("' OR 1=1 --", fixturePassword).isEmpty());
    }

    @Test
    void invalidInputsAreRejectedBeforeRepositoryLookup() {
        AuthService service = new AuthService(repository, hasher);
        for (String username : new String[]{null, "", " \t ", "x".repeat(51)}) {
            assertThrows(ValidationException.class, () -> service.login(username, fixturePassword));
        }
        for (String password : new String[]{null, "", " \t "}) {
            assertThrows(ValidationException.class, () -> service.login("admin", password));
        }
        assertEquals(0, repository.lookupCalls);
    }

    @Test
    void malformedStoredHashFailsClosed() {
        repository.stored = new Admin(7, "admin", "unsupported-format");
        assertTrue(new AuthService(repository, hasher).login("admin", fixturePassword).isEmpty());
    }

    @Test
    void databaseFailureIsNotMisreportedAsWrongPassword() {
        DataAccessException original = new DataAccessException("Simulasi database gagal.", new SQLException("Uji."));
        repository.lookupFailure = original;
        assertSame(original, assertThrows(DataAccessException.class,
                () -> new AuthService(repository, hasher).login("admin", fixturePassword)));
    }

    @Test
    void constructionNeverCreatesAccount() {
        new AuthService(repository, hasher, () -> { fail("Environment tidak boleh dibaca constructor."); return null; });
        assertNull(repository.stored);
        assertEquals(0, repository.insertCalls);
    }

    @Test
    void bootstrapUsesEnvironmentSupplierAndStoresOnlyHash() {
        AuthService service = new AuthService(repository, hasher, () -> fixturePassword);
        assertTrue(service.initializeAdmin(transactionConnection(false, false)));
        assertEquals("admin", repository.stored.getUsername());
        assertFalse(fixturePassword.equals(repository.stored.getPasswordHash()), "Password asli tidak boleh tersimpan.");
        assertTrue(hasher.verify(fixturePassword.toCharArray(), repository.stored.getPasswordHash()));
        assertEquals(1, repository.insertCalls);
        assertFalse(service.initializeAdmin(transactionConnection(false, false)));
        assertEquals(1, repository.insertCalls);
    }

    @Test
    void existingAccountIsNeverResetAndDoesNotRequireEnvironment() {
        // Bootstrap dilarang juga bila akun yang sudah ada bukan bernama admin.
        repository.stored = new Admin(9, "existing", fixtureHash);
        Admin original = repository.stored;
        AuthService service = new AuthService(repository, hasher, () -> {
            fail("Environment tidak diperlukan jika sudah ada akun."); return null;
        });
        assertFalse(service.initializeAdmin(transactionConnection(false, false)));
        assertSame(original, repository.stored);
        assertEquals(0, repository.insertCalls);
    }

    @Test
    void missingOrBlankBootstrapSecretDoesNotCreateAccount() {
        for (String password : new String[]{null, "", " \t "}) {
            AuthService service = new AuthService(repository, hasher, () -> password);
            assertThrows(ValidationException.class, () -> service.initializeAdmin(transactionConnection(false, false)));
            assertNull(repository.stored);
        }
        assertEquals(0, repository.insertCalls);
    }

    @Test
    void bootstrapPreservesPasswordWhitespace() {
        String password = " " + fixturePassword + " ";
        AuthService service = new AuthService(repository, hasher, () -> password);
        assertTrue(service.initializeAdmin(transactionConnection(false, false)));
        assertTrue(service.login("admin", password).isPresent());
        assertTrue(service.login("admin", password.strip()).isEmpty());
    }

    @Test
    void bootstrapPropagatesInsertFailureWithoutOverwritingAccount() {
        DataAccessException original = new DataAccessException("Simulasi duplicate key saat bootstrap.", new SQLException("Uji.", "23000", 1062));
        repository.insertFailure = original;
        AuthService service = new AuthService(repository, hasher, () -> fixturePassword);
        assertSame(original, assertThrows(DataAccessException.class,
                () -> service.initializeAdmin(transactionConnection(false, false))));
        assertNull(repository.stored);
    }

    @Test
    void bootstrapRequiresCallerTransactionAndNeverManagesItsConnection() {
        AuthService service = new AuthService(repository, hasher, () -> fixturePassword);
        assertThrows(ValidationException.class, () -> service.initializeAdmin(null));
        assertThrows(ValidationException.class, () -> service.initializeAdmin(transactionConnection(true, false)));
        assertThrows(DataAccessException.class, () -> service.initializeAdmin(transactionConnection(false, true)));
        assertEquals(0, repository.insertCalls);
        // Proxy hanya mengizinkan pemeriksaan koneksi; commit/rollback/close akan menggagalkan tes.
        assertTrue(service.initializeAdmin(transactionConnection(false, false)));
    }

    @Test
    void setupFirstAdminCreatesHashedAccountOnlyWhenEmpty() {
        AuthService service = new AuthService(repository, hasher, () -> null);
        Admin created = service.setupFirstAdmin(transactionConnection(false, false), " pengelola ", fixturePassword);
        assertEquals("pengelola", created.getUsername());
        assertTrue(hasher.verify(fixturePassword.toCharArray(), repository.stored.getPasswordHash()));
        assertTrue(service.login("pengelola", fixturePassword).isPresent());
        assertThrows(ValidationException.class,
                () -> service.setupFirstAdmin(transactionConnection(false, false), "kedua", fixturePassword));
        assertEquals(1, repository.insertCalls);
    }

    private static Connection transactionConnection(boolean autoCommit, boolean closed) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getAutoCommit" -> autoCommit;
                    case "isClosed" -> closed;
                    default -> throw new AssertionError("AuthService tidak boleh memanggil " + method.getName());
                });
    }

    /** Seluruh akun tes hanya berada dalam memori, tidak terhubung ke MySQL. */
    private static final class MemoryAdminRepository extends AdminRepository {
        private Admin stored;
        private String lastUsername;
        private int lookupCalls;
        private int insertCalls;
        private DataAccessException lookupFailure;
        private DataAccessException insertFailure;

        @Override
        public Optional<Admin> findByUsername(String username) {
            lookupCalls++;
            lastUsername = username;
            if (lookupFailure != null) { throw lookupFailure; }
            return stored != null && stored.getUsername().equals(username) ? Optional.of(stored) : Optional.empty();
        }

        @Override
        public boolean existsAny(Connection connection) {
            return stored != null;
        }

        @Override
        public long insert(Connection connection, Admin admin) {
            insertCalls++;
            if (insertFailure != null) { throw insertFailure; }
            stored = new Admin(1, admin.getUsername(), admin.getPasswordHash());
            return 1;
        }
    }
}
