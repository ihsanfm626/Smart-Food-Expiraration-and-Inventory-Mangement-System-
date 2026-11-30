package id.ac.unsil.freshstock.controller;

/** Hasil untuk GUI: kegagalan tidak membawa data, exception, atau stack trace. */
public record ControllerResult<T>(boolean success, T data, Code code, String message) {

    public enum Code { SUCCESS, VALIDATION_ERROR, AUTH_REQUIRED, AUTH_FAILED, DATA_ERROR, OPERATION_FAILED }

    public ControllerResult {
        if (code == null || message == null || success != (code == Code.SUCCESS) || (!success && data != null)) {
            throw new IllegalArgumentException("Hasil controller tidak konsisten.");
        }
    }

    public static <T> ControllerResult<T> success(T data) {
        return new ControllerResult<>(true, data, Code.SUCCESS, "Operasi berhasil.");
    }

    public static <T> ControllerResult<T> failure(Code code, String message) {
        return new ControllerResult<>(false, null, code, message);
    }
}
