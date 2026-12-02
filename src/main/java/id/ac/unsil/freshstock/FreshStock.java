package id.ac.unsil.freshstock;

import id.ac.unsil.freshstock.controller.*;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.service.AuthService;
import id.ac.unsil.freshstock.view.*;
import java.util.function.Supplier;
import javax.swing.*;

/** Entry point desktop; bootstrap hanya dijalankan pada startup aplikasi normal. */
public final class FreshStock {
    private FreshStock() { }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            UiSupport.installLookAndFeel(); AuthService authService = new AuthService(); AdminSession session = new AdminSession();
            UiContext context = new UiContext(new AuthController(authService, session), new ProductController(session), new InventoryController(session));
            launch(context, bootstrap(authService));
        });
    }

    /** Injection untuk smoke test tanpa menjalankan bootstrap/database nyata. */
    public static void launch(UiContext context, Supplier<ControllerResult<Void>> initialize) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Aplikasi Swing harus dimulai pada EDT."); }
        new ApplicationWindows(context, initialize).showLogin(true);
    }

    public static Supplier<ControllerResult<Void>> bootstrap(AuthService service) {
        return () -> {
            try { service.initializeAdmin(); return ControllerResult.success(null); }
            catch (ValidationException exception) { return ControllerResult.failure(ControllerResult.Code.VALIDATION_ERROR, exception.getMessage()); }
            catch (DataAccessException exception) { return ControllerResult.failure(ControllerResult.Code.DATA_ERROR, "Tidak dapat terhubung ke freshstock_pbo. Periksa MySQL/Laragon dan konfigurasi koneksi."); }
        };
    }

    private static final class ApplicationWindows {
        private final UiContext context;
        private final Supplier<ControllerResult<Void>> initialize;
        private JFrame current;

        ApplicationWindows(UiContext context, Supplier<ControllerResult<Void>> initialize) {
            this.context = context; this.initialize = initialize;
            context.setSessionExpired(() -> { context.auth.logout(); showLogin(false); });
        }

        void showLogin(boolean prepare) {
            context.nextGeneration(); if (current != null) { current.dispose(); }
            LoginFrame login = new LoginFrame(context, this::showMain, prepare ? initialize : () -> ControllerResult.success(null), prepare);
            current = login; login.setVisible(true); login.initializeAdministrator();
        }

        void showMain() {
            context.nextGeneration(); if (current != null) { current.dispose(); }
            MainFrame main = new MainFrame(context, () -> showLogin(false)); current = main; main.setVisible(true); main.showPage("Dashboard");
        }
    }
}
