package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.service.AuthService;
import java.util.Objects;
import java.util.Optional;

/** Kontrak login/logout untuk View, tanpa referensi Swing. */
public class AuthController extends ControllerSupport {

    private final AuthService auth;

    public AuthController(AdminSession session) { this(new AuthService(), session); }

    public AuthController(AuthService auth, AdminSession session) {
        super(session);
        this.auth = Objects.requireNonNull(auth);
    }


    public ControllerResult<AdminSession.SessionAdmin> login(String username, String password) {
        long attempt = session.beginLogin();
        boolean[] rejected = new boolean[1];
        ControllerResult<AdminSession.SessionAdmin> result = execute(() -> {
            if (username == null || username.isBlank() || password == null || password.isBlank()) {
                throw new ValidationException("Username dan password wajib diisi.");
            }
            var admin = auth.login(username, password);
            if (admin.isEmpty()) { rejected[0] = true; return null; }
            if (!session.completeLogin(attempt, admin.get())) { return null; }
            return session.currentAdmin().orElse(null);
        });
        if (!session.isAttemptCurrent(attempt)) {
            return ControllerResult.failure(ControllerResult.Code.AUTH_REQUIRED, "Proses login dibatalkan karena sesi berubah.");
        }
        if (result.success() && rejected[0]) {
            return ControllerResult.failure(ControllerResult.Code.AUTH_FAILED, "Username atau password salah.");
        }
        return result;
    }

    public ControllerResult<AdminSession.SessionAdmin> setupFirstAdmin(String username, String password) {
        long attempt = session.beginLogin();
        ControllerResult<AdminSession.SessionAdmin> result = execute(() -> {
            if (username == null || username.isBlank() || password == null || password.isBlank()) {
                throw new ValidationException("Username dan password wajib diisi.");
            }
            var created = auth.setupFirstAdmin(username, password);
            if (!session.completeLogin(attempt, created)) { return null; }
            return session.currentAdmin().orElse(null);
        });
        if (!session.isAttemptCurrent(attempt)) {
            return ControllerResult.failure(ControllerResult.Code.AUTH_REQUIRED, "Proses setup dibatalkan karena sesi berubah.");
        }
        return result;
    }

    public ControllerResult<Void> logout() {
        session.logout();
        return ControllerResult.success(null);
    }

    public Optional<AdminSession.SessionAdmin> currentAdmin() { return session.currentAdmin(); }
}