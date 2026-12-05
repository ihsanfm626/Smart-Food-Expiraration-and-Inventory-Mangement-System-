package id.ac.unsil.freshstock.config;

import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JdbcTransactionTest {

    @Test
    void commitsReturnsResultAndClosesSameConnection() {
        FakeConnection fake = new FakeConnection();
        String result = new JdbcTransaction(() -> fake.connection).execute(connection -> {
            assertSame(fake.connection, connection);
            assertFalse(connection.getAutoCommit());
            return "hasil";
        });
        assertEquals("hasil", result);
        assertEquals(List.of("begin", "commit", "close"), fake.events);
        assertTrue(fake.closed);
    }

    @Test
    void runtimeFailureIsPreservedAndRolledBack() {
        FakeConnection fake = new FakeConnection();
        ValidationException original = new ValidationException("Input tidak valid.");
        assertSame(original, assertThrows(ValidationException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> { throw original; })));
        assertEquals(List.of("begin", "rollback", "close"), fake.events);
    }

    @Test
    void sqlFailureKeepsOriginalCause() {
        FakeConnection fake = new FakeConnection();
        SQLException original = new SQLException("Kegagalan uji.", "45000");
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> { throw original; }));
        assertSame(original, error.getCause());
        assertEquals(List.of("begin", "rollback", "close"), fake.events);
    }

    @Test
    void commitFailureRollsBackAndKeepsCause() {
        FakeConnection fake = new FakeConnection();
        fake.commitFailure = new SQLException("Commit gagal.");
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> 42));
        assertSame(fake.commitFailure, error.getCause());
        assertEquals(List.of("begin", "commit", "rollback", "close"), fake.events);
    }

    @Test
    void rollbackAndCloseFailuresDoNotHideMainFailure() {
        FakeConnection fake = new FakeConnection();
        fake.rollbackFailure = new SQLException("Rollback gagal.");
        fake.closeFailure = new SQLException("Close gagal.");
        ValidationException original = new ValidationException("Kegagalan utama.");
        assertSame(original, assertThrows(ValidationException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> { throw original; })));
        assertArrayEquals(new Throwable[]{fake.rollbackFailure, fake.closeFailure}, original.getSuppressed());
        assertEquals(List.of("begin", "rollback", "close"), fake.events);
    }

    @Test
    void rollbackFailureIsSuppressedOnOriginalSqlException() {
        FakeConnection fake = new FakeConnection();
        fake.rollbackFailure = new SQLException("Rollback gagal.");
        SQLException original = new SQLException("Kegagalan utama.");
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> { throw original; }));
        assertSame(original, error.getCause());
        assertArrayEquals(new Throwable[]{fake.rollbackFailure}, original.getSuppressed());
        assertTrue(fake.closed);
    }

    @Test
    void errorAlsoRollsBackAndCloses() {
        FakeConnection fake = new FakeConnection();
        AssertionError original = new AssertionError("Kegagalan uji.");
        assertSame(original, assertThrows(AssertionError.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> { throw original; })));
        assertEquals(List.of("begin", "rollback", "close"), fake.events);
    }

    @Test
    void openingFailureKeepsCauseAndDoesNotRunWork() {
        SQLException original = new SQLException("Open gagal.");
        JdbcTransaction transaction = new JdbcTransaction(() -> { throw original; });
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> transaction.execute(connection -> { fail("Callback tidak boleh dijalankan."); return null; }));
        assertSame(original, error.getCause());
    }

    @Test
    void beginFailureClosesWithoutRunningWork() {
        FakeConnection fake = new FakeConnection();
        fake.beginFailure = new SQLException("Begin gagal.");
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> {
                    fail("Callback tidak boleh dijalankan."); return null;
                }));
        assertSame(fake.beginFailure, error.getCause());
        assertEquals(List.of("begin", "close"), fake.events);
    }

    @Test
    void closeFailureAfterCommitIsReportedWithoutFalseRollback() {
        FakeConnection fake = new FakeConnection();
        fake.closeFailure = new SQLException("Close gagal.");
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> new JdbcTransaction(() -> fake.connection).execute(connection -> null));
        assertSame(fake.closeFailure, error.getCause());
        assertTrue(error.isCommitted());
        assertEquals(List.of("begin", "commit", "close"), fake.events);
    }

    @Test
    void activeConnectionGuardRejectsNullClosedAndAutocommit() throws SQLException {
        assertThrows(ValidationException.class, () -> JdbcTransaction.requireActive(null));
        FakeConnection fake = new FakeConnection();
        assertThrows(ValidationException.class, () -> JdbcTransaction.requireActive(fake.connection));
        fake.connection.setAutoCommit(false);
        assertDoesNotThrow(() -> JdbcTransaction.requireActive(fake.connection));
        fake.connection.close();
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> JdbcTransaction.requireActive(fake.connection));
        assertInstanceOf(SQLException.class, error.getCause());
    }

    @Test
    void nullWorkIsRejectedBeforeOpeningConnection() {
        JdbcTransaction transaction = new JdbcTransaction(() -> {
            fail("Koneksi tidak boleh dibuka."); return null;
        });
        assertThrows(NullPointerException.class, () -> transaction.execute(null));
    }

    /** Simulasi lifecycle JDBC saja, tanpa driver atau database. */
    private static final class FakeConnection {
        private final List<String> events = new ArrayList<>();
        private boolean autoCommit = true;
        private boolean closed;
        private SQLException beginFailure;
        private SQLException commitFailure;
        private SQLException rollbackFailure;
        private SQLException closeFailure;
        private final Connection connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setAutoCommit":
                            events.add("begin");
                            if (beginFailure != null) { throw beginFailure; }
                            autoCommit = (boolean) args[0];
                            return null;
                        case "getAutoCommit": return autoCommit;
                        case "isClosed": return closed;
                        case "commit":
                            events.add("commit");
                            if (commitFailure != null) { throw commitFailure; }
                            return null;
                        case "rollback":
                            events.add("rollback");
                            if (rollbackFailure != null) { throw rollbackFailure; }
                            return null;
                        case "close":
                            events.add("close"); closed = true;
                            if (closeFailure != null) { throw closeFailure; }
                            return null;
                        case "toString": return "FakeConnection";
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        default: throw new SQLFeatureNotSupportedException(method.getName());
                    }
                });
    }
}
