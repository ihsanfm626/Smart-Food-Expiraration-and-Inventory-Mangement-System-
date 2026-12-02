package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.*;
import java.awt.*;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;

/** Wiring controller dan eksekusi background bersama. Tidak menyimpan password. */
public final class UiContext {
    public final AuthController auth;
    public final ProductController products;
    public final InventoryController inventory;
    private final BiConsumer<Component, String> errorHandler;
    private Runnable sessionExpired = () -> { };
    private Runnable busyChanged = () -> { };
    private int activeTasks;
    private long generation;

    public UiContext(AuthController auth, ProductController products, InventoryController inventory) {
        this(auth, products, inventory, (owner, message) -> JOptionPane.showMessageDialog(owner, message, "FreshStock", JOptionPane.ERROR_MESSAGE));
    }

    UiContext(AuthController auth, ProductController products, InventoryController inventory, BiConsumer<Component, String> errorHandler) {
        this.auth = Objects.requireNonNull(auth); this.products = Objects.requireNonNull(products);
        this.inventory = Objects.requireNonNull(inventory); this.errorHandler = Objects.requireNonNull(errorHandler);
    }

    public void setSessionExpired(Runnable action) { sessionExpired = action; }
    public void setBusyChanged(Runnable action) { busyChanged = action; }
    public boolean isBusy() { return activeTasks > 0; }
    public void nextGeneration() { generation++; busyChanged = () -> { }; }
    public void error(Component owner, String message) { errorHandler.accept(owner, message); }
    public boolean confirm(Component owner, String message) {
        return JOptionPane.showConfirmDialog(owner, message, "Konfirmasi FreshStock", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }
    public void info(Component owner, String message) { JOptionPane.showMessageDialog(owner, message, "FreshStock", JOptionPane.INFORMATION_MESSAGE); }

    public void form(Component owner, Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException | id.ac.unsil.freshstock.exception.ValidationException exception) { error(owner, exception.getMessage()); }
    }

    public void scheduleRefresh(JComponent owner, Runnable refreshAction) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Mulai pekerjaan GUI pada EDT."); }
        if (Boolean.TRUE.equals(owner.getClientProperty("freshstock.busy"))) {
            owner.putClientProperty("freshstock.pendingRefresh", refreshAction);
            return;
        }
        refreshAction.run();
    }

    public <T> void run(JComponent owner, JLabel status, Supplier<ControllerResult<T>> operation, Consumer<T> success) {
        run(owner, status, operation, success, () -> { });
    }

    public <T> void run(JComponent owner, JLabel status, Supplier<ControllerResult<T>> operation, Consumer<T> success, Runnable failure) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Mulai pekerjaan GUI pada EDT."); }
        if (Boolean.TRUE.equals(owner.getClientProperty("freshstock.busy"))) { return; }
        long taskGeneration = generation;
        owner.putClientProperty("freshstock.busy", true);
        Map<Component, Boolean> states = new IdentityHashMap<>(); disable(owner, states);
        activeTasks++; busyChanged.run(); status.setForeground(UiSupport.MUTED); status.setText("Memproses data…");
        owner.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<ControllerResult<T>, Void>() {
            @Override protected ControllerResult<T> doInBackground() { return operation.get(); }
            @Override protected void done() {
                states.forEach(Component::setEnabled); owner.putClientProperty("freshstock.busy", false);
                owner.setCursor(Cursor.getDefaultCursor()); activeTasks--; busyChanged.run();
                if (taskGeneration != generation) { owner.putClientProperty("freshstock.pendingRefresh", null); return; }
                ControllerResult<T> result;
                try { result = get(); }
                catch (InterruptedException exception) {
                    Thread.currentThread().interrupt(); result = ControllerResult.failure(ControllerResult.Code.OPERATION_FAILED, "Pekerjaan terhenti. Muat ulang data.");
                } catch (ExecutionException | java.util.concurrent.CancellationException exception) {
                    result = ControllerResult.failure(ControllerResult.Code.OPERATION_FAILED, "Operasi belum berhasil. Silakan coba kembali.");
                }
                if (result.success()) {
                    try {
                        status.setForeground(UiSupport.MUTED); status.setText("Data siap.");
                        success.accept(result.data());
                    } catch (RuntimeException callbackFailure) {
                        status.setForeground(UiSupport.DANGER);
                        status.setText("Gagal memperbarui tampilan. Muat ulang halaman.");
                        error(owner, "Terjadi kesalahan saat menampilkan data. Silakan muat ulang halaman.");
                    }
                } else {
                    status.setForeground(UiSupport.DANGER); status.setText(result.message());
                    try { failure.run(); } catch (RuntimeException ignored) { /* Pastikan error utama tetap tampil. */ }
                    if (result.code() == ControllerResult.Code.AUTH_REQUIRED) { sessionExpired.run(); }
                    else { error(owner, result.message()); }
                }
                Object pending = owner.getClientProperty("freshstock.pendingRefresh");
                if (pending instanceof Runnable nextRefresh) {
                    owner.putClientProperty("freshstock.pendingRefresh", null);
                    SwingUtilities.invokeLater(nextRefresh);
                }
            }
        }.execute();
    }

    private static void disable(Component component, Map<Component, Boolean> states) {
        captureStates(component, states);
        states.keySet().forEach(target -> target.setEnabled(false));
    }

    private static void captureStates(Component component, Map<Component, Boolean> states) {
        states.put(component, component.isEnabled());
        // Kontrol komposit mengelola komponen internalnya sendiri lewat setEnabled().
        if (component instanceof JSpinner || component instanceof JComboBox<?> || component instanceof JScrollBar) {
            return;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) { captureStates(child, states); }
        }
    }

    public static <T> ControllerResult<T> failure(ControllerResult<?> result) { return ControllerResult.failure(result.code(), result.message()); }
}

