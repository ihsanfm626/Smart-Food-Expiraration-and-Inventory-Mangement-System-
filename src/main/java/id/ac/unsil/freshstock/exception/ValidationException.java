package id.ac.unsil.freshstock.exception;

/**
 * Menandakan input atau operasi tidak memenuhi aturan validasi aplikasi.
 */
public class ValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }

    public ValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
