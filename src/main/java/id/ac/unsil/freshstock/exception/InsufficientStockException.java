package id.ac.unsil.freshstock.exception;

/**
 * Menandakan stok yang tersedia tidak mencukupi jumlah yang diminta.
 */
public class InsufficientStockException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InsufficientStockException(String message) {
        super(message);
    }

    public InsufficientStockException(String message, Throwable cause) {
        super(message, cause);
    }
}
