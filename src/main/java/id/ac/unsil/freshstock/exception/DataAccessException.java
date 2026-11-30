package id.ac.unsil.freshstock.exception;

/**
 * Menandakan kegagalan konfigurasi atau akses database.
 */
public class DataAccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DataAccessException(String message) {
        super(message);
    }

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
