package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.InsufficientStockException;
import id.ac.unsil.freshstock.exception.ValidationException;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import static id.ac.unsil.freshstock.controller.ControllerResult.Code.*;

/** Guard sesi dan penerjemahan error yang sama untuk seluruh controller. */
abstract class ControllerSupport {

    protected final AdminSession session;

    ControllerSupport(AdminSession session) { this.session = Objects.requireNonNull(session); }

    protected <T> ControllerResult<T> authenticated(Function<AdminSession.State, T> action) {
        var current = session.state();
        if (current.isEmpty()) { return ControllerResult.failure(AUTH_REQUIRED, "Silakan login terlebih dahulu."); }
        AdminSession.State state = current.get();
        ControllerResult<T> result = execute(() -> action.apply(state));
        // Hasil pekerjaan lama tidak boleh ditampilkan setelah logout/pergantian login.
        return session.isCurrent(state) ? result : ControllerResult.failure(AUTH_REQUIRED, "Sesi telah berakhir. Silakan login kembali.");
    }

    protected static <T> ControllerResult<T> execute(Supplier<T> action) {
        try {
            return ControllerResult.success(action.get());
        } catch (ValidationException | InsufficientStockException exception) {
            String message = exception.getMessage();
            return ControllerResult.failure(VALIDATION_ERROR,
                    message == null || message.isBlank() ? "Input tidak valid." : message);
        } catch (DataAccessException exception) {
            String message = exception.isCommitted()
                    ? "Transaksi sudah tersimpan di database, tetapi koneksi gagal ditutup. Muat ulang data dan periksa riwayat sebelum mencoba lagi."
                    : "Operasi database gagal. Periksa koneksi lalu coba kembali.";
            return ControllerResult.failure(DATA_ERROR, message);
        } catch (IllegalArgumentException exception) {
            return ControllerResult.failure(VALIDATION_ERROR, "Format input tidak valid.");
        } catch (RuntimeException exception) {
            return ControllerResult.failure(OPERATION_FAILED, "Operasi belum berhasil. Silakan coba kembali.");
        }
    }

    protected static void requirePositive(long id, String label) {
        if (id <= 0) { throw new ValidationException(label + " harus positif."); }
    }
}
