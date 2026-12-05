package id.ac.unsil.freshstock.exception;

/**
 * Menandakan kegagalan konfigurasi atau akses database.
 */
public class DataAccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final boolean committed;

    public DataAccessException(String message) {
        this(message, null, false);
    }

    public DataAccessException(String message, Throwable cause) {
        this(message, cause, false);
    }

    public DataAccessException(String message, Throwable cause, boolean committed) {
        super(message, cause);
        this.committed = committed;
    }

    /** True bila kegagalan terjadi saat penutupan koneksi setelah commit berhasil. */
    public boolean isCommitted() {
        return committed;
    }
}
