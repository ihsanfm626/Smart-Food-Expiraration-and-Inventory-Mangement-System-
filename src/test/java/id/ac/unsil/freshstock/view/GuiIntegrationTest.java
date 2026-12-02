package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.FreshStock;
import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.AuthService;
import id.ac.unsil.freshstock.service.SmartInventoryService;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Tes kontrak View dengan controller fixture; tidak menggunakan database. */
class GuiIntegrationTest {
    @BeforeAll static void configureAppearance() throws Exception { SwingUtilities.invokeAndWait(UiSupport::installLookAndFeel); }
    @Test void sortingKeepsSelectionMappedToOriginalRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DataTable<Integer> table = new DataTable<>("Angka"); table.setRows(List.of(20, 3), value -> new Object[]{value});
            table.table().getRowSorter().toggleSortOrder(0); table.table().setRowSelectionInterval(0, 0);
            assertEquals(3, table.selected().orElseThrow()); assertFalse(table.table().isCellEditable(0, 0));
            assertThrows(UnsupportedOperationException.class, () -> table.rows().add(10));
        });
    }

    @Test void mixedMoneyAndUnavailableLabelsCanBeSorted() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DataTable<Object> table = new DataTable<>("Harga");
            table.setRows(List.of(new BigDecimal("10000"), "Tidak dapat dijual"), value -> new Object[]{value});
            assertEquals(Object.class, table.table().getColumnClass(0));
            assertDoesNotThrow(() -> table.table().getRowSorter().toggleSortOrder(0));
        });
    }

    @Test void viewRejectsUpdatesOutsideEdt() { assertThrows(IllegalStateException.class, () -> new DataTable<>("Test")); }

    @Test void lossProjectionUsesExistingPolicy() {
        GuiFixtures fixture = new GuiFixtures(); var dto = fixture.smart.describe(List.of(fixture.batch), fixture.today).getFirst();
        assertEquals(fixture.smart.potentialLoss(List.of(fixture.batch), fixture.today), dto.potentialLoss());
        assertEquals(new BigDecimal("48000"), dto.potentialLoss());
        assertEquals(new BigDecimal("10000"), dto.discountedPrice().orElseThrow());
    }

    @Test void bootstrapIsExplicitAndUsesExistingAuthService() {
        AtomicBoolean called = new AtomicBoolean(); AuthService service = new AuthService() {
            @Override public boolean initializeAdmin() { called.set(true); return false; }
        };
        var task = FreshStock.bootstrap(service); assertFalse(called.get()); assertTrue(task.get().success()); assertTrue(called.get());
    }

    @Test void bootstrapReportsConfigurationFailureWithoutResettingAccounts() {
        AuthService service = new AuthService() { @Override public boolean initializeAdmin() { throw new ValidationException("FRESHSTOCK_ADMIN_PASSWORD wajib diisi"); } };
        var result = FreshStock.bootstrap(service).get(); assertEquals(ControllerResult.Code.VALIDATION_ERROR, result.code()); assertTrue(result.message().contains("FRESHSTOCK_ADMIN_PASSWORD"));
    }

    @Test void bootstrapHidesDatabaseInternalError() {
        AuthService service = new AuthService() { @Override public boolean initializeAdmin() { throw new DataAccessException("internal-credentials"); } };
        var result = FreshStock.bootstrap(service).get(); assertEquals(ControllerResult.Code.DATA_ERROR, result.code()); assertFalse(result.message().contains("internal-credentials"));
    }

    @Test void previewIsClearedWhenQuantityOrPageChanges() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); AtomicReference<StockPanel> reference = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { var panel = new StockPanel(fixture.context); reference.set(panel); panel.refresh(); }); waitIdle(fixture.context);
        StockPanel panel = reference.get();
        SwingUtilities.invokeAndWait(() -> button(panel, "previewSale").doClick()); waitIdle(fixture.context);
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(button(panel, "confirmSale").isEnabled());
            List<JSpinner> spinners = components(panel, JSpinner.class); spinners.get(1).setValue(2);
            assertFalse(button(panel, "confirmSale").isEnabled()); button(panel, "previewSale").doClick();
        }); waitIdle(fixture.context);
        SwingUtilities.invokeAndWait(() -> { assertTrue(button(panel, "confirmSale").isEnabled()); panel.onHide(); assertFalse(button(panel, "confirmSale").isEnabled()); });
        assertEquals(2, fixture.previewCalls.get()); assertTrue(fixture.errors.isEmpty());
    }

    @Test void saleQuantitySpinnerAndControlsRemainEditableAfterRefresh() throws Exception {
        GuiFixtures fixture = new GuiFixtures();
        AtomicReference<StockPanel> reference = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { var panel = new StockPanel(fixture.context); reference.set(panel); panel.refresh(); });
        waitIdle(fixture.context);
        SwingUtilities.invokeAndWait(() -> {
            JSpinner saleSpinner = components(reference.get(), JSpinner.class).get(1);
            assertTrue(saleSpinner.isEnabled());
            var textField = ((JSpinner.DefaultEditor) saleSpinner.getEditor()).getTextField();
            assertTrue(textField.isEnabled());
            assertTrue(textField.isEditable());
            for (Component child : saleSpinner.getComponents()) {
                assertTrue(child.isEnabled());
            }
            textField.setText("3");
            button(reference.get(), "previewSale").doClick();
        });
        waitIdle(fixture.context);
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(button(reference.get(), "confirmSale").isEnabled());
            assertEquals(3, UiSupport.quantity(components(reference.get(), JSpinner.class).get(1)));
        });
    }

    @Test void emptyStateAllPanelsLoadWithoutDatabase() throws Exception {
        var session = new id.ac.unsil.freshstock.controller.AdminSession();
        GuiFixtures fixture = new GuiFixtures();
        var products = new id.ac.unsil.freshstock.controller.ProductController(session) {
            @Override public ControllerResult<List<FoodProduct>> loadProducts() { return ControllerResult.success(List.of()); }
            @Override public ControllerResult<List<FoodProduct>> searchProducts(String query) { return loadProducts(); }
            @Override public ControllerResult<List<Category>> loadCategories() { return ControllerResult.success(List.of()); }
        };
        var inventory = new id.ac.unsil.freshstock.controller.InventoryController(session) {
            @Override public ControllerResult<id.ac.unsil.freshstock.service.DashboardService.DashboardView> loadDashboard() {
                return ControllerResult.success(new id.ac.unsil.freshstock.service.DashboardService().summarize(List.of(), List.of(), List.of(), List.of(), fixture.today));
            }
            @Override public ControllerResult<SmartInventoryService.SmartView> loadSmartInventory(Long id, BatchStatus status) { return ControllerResult.success(fixture.smart.summarize(List.of(), List.of(), fixture.today)); }
            @Override public ControllerResult<List<SmartInventoryService.BatchView>> loadBatches(Long id, BatchStatus status) { return ControllerResult.success(List.of()); }
            @Override public ControllerResult<List<SmartInventoryService.ProductStock>> loadProductStocks() { return ControllerResult.success(List.of()); }
            @Override public ControllerResult<HistoryPage> loadHistory(TransactionType type, Long id, java.time.LocalDateTime from, java.time.LocalDateTime to) { return fixture.inventory.loadHistory(type, id, from, to); }
        };
        UiContext context = new UiContext(fixture.auth, products, inventory, (owner, message) -> fixture.errors.add(message));
        AtomicReference<List<Refreshable>> pages = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> pages.set(List.of(new DashboardPanel(context), new CategoryPanel(context), new ProductPanel(context), new StockPanel(context), new SmartInventoryPanel(context), new HistoryPanel(context))));
        for (Refreshable page : pages.get()) { SwingUtilities.invokeAndWait(page::refresh); waitIdle(context); }
        assertTrue(fixture.errors.isEmpty());
    }

    @Test void previewArrivingAfterPageHideIsDiscarded() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); AtomicReference<StockPanel> reference = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { reference.set(new StockPanel(fixture.context)); reference.get().refresh(); }); waitIdle(fixture.context);
        var release = new java.util.concurrent.CountDownLatch(1); fixture.previewRelease.set(release);
        SwingUtilities.invokeAndWait(() -> { button(reference.get(), "previewSale").doClick(); reference.get().onHide(); });
        release.countDown(); waitIdle(fixture.context);
        SwingUtilities.invokeAndWait(() -> assertFalse(button(reference.get(), "confirmSale").isEnabled()));
    }

    @Test void allNavigationAndTransactionTabsRenderAtSupportedSizes() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing");
        GuiFixtures fixture = new GuiFixtures(); AtomicReference<MainFrame> reference = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { UiSupport.installLookAndFeel(); MainFrame frame = new MainFrame(fixture.context, () -> { }); reference.set(frame); frame.setVisible(true); });
        try {
            MainFrame frame = reference.get(); assertEquals(6, frame.pageNames().size());
            for (String name : frame.pageNames()) {
                SwingUtilities.invokeAndWait(() -> frame.showPage(name)); waitIdle(fixture.context);
                SwingUtilities.invokeAndWait(() -> {
                    assertTrue(button(frame, "nav:" + name).isSelected());
                    snapshot(frame, name.replaceAll("[^A-Za-z]", "") + ".png");
                    if (name.equals("Stok & Transaksi") || name.equals("Smart Inventory")) {
                        var tabs = components(frame, JTabbedPane.class).stream().filter(Component::isShowing).findFirst().orElseThrow();
                        for (int index = 0; index < tabs.getTabCount(); index++) {
                            tabs.setSelectedIndex(index); frame.validate(); snapshot(frame, name.replaceAll("[^A-Za-z]", "") + "-tab" + index + ".png");
                            frame.setSize(1000, 650); frame.validate(); snapshot(frame, name.replaceAll("[^A-Za-z]", "") + "-tab" + index + "-minimum.png");
                            for (JTable table : components(frame, JTable.class)) {
                                if (table.isShowing() && table.getParent() instanceof JViewport viewport) {
                                    assertTrue(viewport.getHeight() >= table.getRowHeight(), "Viewport tabel harus menyediakan sedikitnya satu baris; gunakan scroll halaman");
                                }
                            }
                            frame.setSize(1200, 760); frame.validate();
                        }
                    }
                    frame.setSize(1000, 650); frame.validate(); snapshot(frame, name.replaceAll("[^A-Za-z]", "") + "-minimum.png");
                    if (name.equals("Dashboard")) {
                        var dashboard = components(frame, DashboardPanel.class).getFirst();
                        var body = components(dashboard, ScrollContent.class).getFirst();
                        assertEquals(0, body.getComponent(0).getY(), "Kartu dashboard harus tetap menempel bagian atas ketika ukuran berubah");
                        assertTrue(body.getComponent(0).getWidth() <= body.getWidth());
                    }
                    frame.setSize(1200, 760); frame.validate();
                });
            }
            assertTrue(fixture.errors.isEmpty());
        } finally { SwingUtilities.invokeAndWait(() -> reference.get().dispose()); }
    }

    @Test void loginMasksPasswordValidatesAndClearsItAfterSuccess() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing"); GuiFixtures fixture = new GuiFixtures(); fixture.auth.logout();
        AtomicReference<LoginFrame> reference = new AtomicReference<>(); AtomicBoolean routed = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> {
            LoginFrame frame = new LoginFrame(fixture.context, () -> routed.set(true), () -> ControllerResult.success(null));
            reference.set(frame); frame.setVisible(true); frame.initializeAdministrator();
        });
        try {
            waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> {
                var frame = reference.get(); assertTrue(button(frame, "login").isEnabled()); button(frame, "login").doClick(); assertEquals(1, fixture.errors.size());
                JPasswordField password = components(frame, JPasswordField.class).getFirst(); assertTrue(password.echoCharIsSet());
                snapshot(frame, "Login.png");
                components(frame, JTextField.class).stream().filter(value -> "username".equals(value.getName())).findFirst().orElseThrow().setText("gui-test");
                password.setText("memory-only"); button(frame, "login").doClick();
            }); waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> { assertTrue(routed.get()); assertEquals(0, components(reference.get(), JPasswordField.class).getFirst().getPassword().length); });
        } finally { SwingUtilities.invokeAndWait(() -> reference.get().dispose()); }
    }

    @Test void entryPointLaunchesLoginWithInjectedBootstrap() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing"); GuiFixtures fixture = new GuiFixtures(); fixture.auth.logout(); AtomicBoolean called = new AtomicBoolean();
        try {
            SwingUtilities.invokeAndWait(() -> FreshStock.launch(fixture.context, () -> { called.set(true); return ControllerResult.success(null); })); waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> { assertTrue(called.get()); assertTrue(java.util.Arrays.stream(Window.getWindows()).anyMatch(window -> window instanceof LoginFrame && window.isShowing())); });
        } finally { SwingUtilities.invokeAndWait(() -> { for (Window window : Window.getWindows()) { window.dispose(); } }); }
    }

    @Test void historyTranslatesInclusiveEndIntoExclusiveControllerBoundary() throws Exception {
        GuiFixtures fixture = new GuiFixtures();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new HistoryPanel(fixture.context); var fields = components(panel, JTextField.class);
            fields.get(0).setText("01-11-2026"); fields.get(1).setText("30-11-2026"); panel.refresh();
        }); waitIdle(fixture.context);
        assertEquals(fixture.today.withDayOfMonth(1).atStartOfDay(), fixture.historyFrom.get());
        assertEquals(fixture.today.plusDays(1).atStartOfDay(), fixture.historyTo.get());
    }

    @Test void categoryDialogKeepsInputOnFailureAndSubmitsThroughController() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing"); GuiFixtures fixture = new GuiFixtures();
        AtomicReference<CategoryPanel> panel = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { panel.set(new CategoryPanel(fixture.context)); panel.get().refresh(); }); waitIdle(fixture.context);
        SwingUtilities.invokeLater(() -> textButton(panel.get(), "Tambah kategori").doClick());
        JDialog dialog = waitDialog("Tambah kategori");
        try {
            SwingUtilities.invokeAndWait(() -> textButton(dialog, "Simpan").doClick()); waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> { assertTrue(dialog.isShowing()); assertEquals(1, fixture.errors.size()); components(dialog, JTextField.class).getFirst().setText("Sayuran"); textButton(dialog, "Simpan").doClick(); });
            waitIdle(fixture.context); assertEquals("Sayuran", fixture.createdCategory.get());
            SwingUtilities.invokeAndWait(() -> assertFalse(dialog.isShowing()));
        } finally { SwingUtilities.invokeAndWait(dialog::dispose); }
    }

    @Test void productDialogValidatesAndCreatesCorrectSubclassThroughController() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing"); GuiFixtures fixture = new GuiFixtures();
        AtomicReference<ProductPanel> panel = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> { panel.set(new ProductPanel(fixture.context)); panel.get().refresh(); }); waitIdle(fixture.context);
        SwingUtilities.invokeLater(() -> textButton(panel.get(), "Tambah produk").doClick());
        JDialog dialog = waitDialog("Tambah produk");
        try {
            SwingUtilities.invokeAndWait(() -> {
                textButton(dialog, "Simpan produk").doClick(); assertNull(fixture.createdProduct.get()); assertFalse(fixture.errors.isEmpty());
                var fields = components(dialog, JTextField.class).stream().filter(field -> field.getClass() == JTextField.class).toList();
                fields.get(0).setText("GUI-PACK"); fields.get(1).setText("Biskuit"); fields.get(2).setText("15000");
                for (JComboBox<?> combo : components(dialog, JComboBox.class)) {
                    if (combo.getItemCount() > 0 && combo.getItemAt(0) instanceof FoodType) { combo.setSelectedItem(FoodType.PACKAGED); }
                    if (combo.getItemCount() > 0 && combo.getItemAt(0) instanceof StorageType) { combo.setSelectedItem(StorageType.ROOM); }
                }
                textButton(dialog, "Simpan produk").doClick();
            }); waitIdle(fixture.context);
            assertInstanceOf(PackagedFood.class, fixture.createdProduct.get()); assertEquals(new BigDecimal("15000"), fixture.createdProduct.get().getSellingPrice());
            SwingUtilities.invokeAndWait(() -> assertFalse(dialog.isShowing()));
        } finally { SwingUtilities.invokeAndWait(dialog::dispose); }
    }

    @Test void tablePreservesSortingAndColumnWidthsAcrossRefresh() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DataTable<Integer> table = new DataTable<Integer>("Angka", "Label").widths(85, 220);
            table.setRows(List.of(20, 3), value -> new Object[]{value, "Item " + value});
            table.table().getRowSorter().toggleSortOrder(0);
            var beforeKeys = List.copyOf(table.table().getRowSorter().getSortKeys());
            table.setRows(List.of(30, 5, 12), value -> new Object[]{value, "Item " + value});
            assertEquals(beforeKeys, table.table().getRowSorter().getSortKeys());
            assertEquals(85, table.table().getColumnModel().getColumn(0).getPreferredWidth());
            assertEquals(220, table.table().getColumnModel().getColumn(1).getPreferredWidth());
        });
    }

    @Test void smartRiskTableMatchesPotentialLossEvenWhenStatusFiltered() throws Exception {
        GuiFixtures fixture = new GuiFixtures();
        var session = new id.ac.unsil.freshstock.controller.AdminSession();
        var admin = new Admin(1, "gui-test", "in-memory-test-hash");
        var auth = new id.ac.unsil.freshstock.controller.AuthController(new AuthService() {
            @Override public java.util.Optional<Admin> login(String name, String password) { return java.util.Optional.of(admin); }
        }, session);
        auth.login("gui-test", "memory-only");
        var inventory = new id.ac.unsil.freshstock.controller.InventoryController(session) {
            @Override public ControllerResult<SmartInventoryService.SmartView> loadSmartInventory(Long id, BatchStatus status) {
                var full = fixture.smart.summarize(List.of(fixture.product), List.of(fixture.batch), fixture.today);
                var filtered = fixture.smart.describe(fixture.smart.filter(List.of(fixture.batch), id, status, fixture.today), fixture.today);
                return ControllerResult.success(new SmartInventoryService.SmartView(
                        full.date(), filtered, full.prioritized(), full.nearExpiry(), full.expired(),
                        full.quarantined(), full.restock(), full.physicalStock(), full.sellableStock(), full.potentialLoss()));
            }
        };
        UiContext context = new UiContext(auth, fixture.products, inventory, (owner, msg) -> fixture.errors.add(msg));
        AtomicReference<SmartInventoryPanel> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            SmartInventoryPanel panel = new SmartInventoryPanel(context);
            ref.set(panel);
            components(panel, JComboBox.class).get(1).setSelectedItem(
                    components(panel, JComboBox.class).get(1).getItemAt(BatchStatus.AMAN.ordinal() + 1));
            panel.refresh();
        });
        waitIdle(context);
        SwingUtilities.invokeAndWait(() -> {
            List<JTable> tables = components(ref.get(), JTable.class);
            JTable riskTable = tables.get(3);
            assertEquals(1, riskTable.getRowCount());
            assertTrue(components(ref.get(), JLabel.class).stream().anyMatch(l -> l.getText().contains("48.000")));
        });
    }

    @Test void loginRetryRemainsVisibleWithinMinimumWindowSize() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing");
        GuiFixtures fixture = new GuiFixtures();
        fixture.auth.logout();
        AtomicReference<LoginFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            LoginFrame frame = new LoginFrame(fixture.context, () -> { },
                    () -> ControllerResult.failure(ControllerResult.Code.VALIDATION_ERROR,
                            "FRESHSTOCK_ADMIN_PASSWORD wajib diisi pada environment sebelum menjalankan aplikasi."));
            frame.setSize(420, 500);
            ref.set(frame);
            frame.setVisible(true);
            frame.initializeAdministrator();
        });
        try {
            waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> {
                var retry = button(ref.get(), "retry");
                assertTrue(retry.isVisible());
                assertTrue(retry.getHeight() >= 24);
                snapshot(ref.get(), "Login-error-minimum.png");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> ref.get().dispose());
        }
    }

    @Test void interactiveSetupModeCreatesFirstAdminWithoutEnvironment() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Memerlukan desktop Swing");
        GuiFixtures fixture = new GuiFixtures();
        fixture.auth.logout();
        AtomicBoolean routed = new AtomicBoolean();
        AtomicReference<LoginFrame> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            LoginFrame frame = new LoginFrame(fixture.context, () -> routed.set(true),
                    () -> ControllerResult.failure(ControllerResult.Code.VALIDATION_ERROR, "FRESHSTOCK_ADMIN_PASSWORD belum diisi"),
                    true);
            ref.set(frame);
            frame.setVisible(true);
            frame.initializeAdministrator();
        });
        try {
            waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> {
                var frame = ref.get();
                var create = button(frame, "createAdmin");
                assertTrue(create.isShowing());
                snapshot(frame, "Login-setup.png");
                var setupPass = components(frame, JPasswordField.class).stream()
                        .filter(f -> "setupPassword".equals(f.getName())).findFirst().orElseThrow();
                var setupConfirm = components(frame, JPasswordField.class).stream()
                        .filter(f -> "setupConfirm".equals(f.getName())).findFirst().orElseThrow();
                setupPass.setText("rahasia123");
                setupConfirm.setText("berbeda");
                create.doClick();
                assertEquals(1, fixture.errors.size());
                setupConfirm.setText("rahasia123");
                create.doClick();
            });
            waitIdle(fixture.context);
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(routed.get());
                assertEquals("admin", fixture.auth.currentAdmin().orElseThrow().username());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> ref.get().dispose());
        }
    }

    private static AbstractButton textButton(Container owner, String text) {
        return components(owner, AbstractButton.class).stream().filter(value -> text.equals(value.getText())).findFirst().orElseThrow();
    }

    private static JDialog waitDialog(String title) throws Exception {
        for (int attempt = 0; attempt < 200; attempt++) {
            AtomicReference<JDialog> found = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> { for (Window window : Window.getWindows()) { if (window instanceof JDialog dialog && title.equals(dialog.getTitle()) && dialog.isShowing()) { found.set(dialog); } } });
            if (found.get() != null) { return found.get(); } Thread.sleep(25);
        }
        throw new AssertionError("Dialog tidak muncul: " + title);
    }

    static void waitIdle(UiContext context) throws Exception {
        for (int attempt = 0; attempt < 200; attempt++) {
            AtomicBoolean busy = new AtomicBoolean(); SwingUtilities.invokeAndWait(() -> busy.set(context.isBusy()));
            if (!busy.get()) { return; } Thread.sleep(25);
        }
        fail("Operasi GUI tidak selesai dalam 5 detik");
    }

    private static AbstractButton button(Container owner, String name) {
        return components(owner, AbstractButton.class).stream().filter(value -> name.equals(value.getName())).findFirst().orElseThrow();
    }

    static <T extends Component> List<T> components(Container root, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) { result.add(type.cast(component)); }
            if (component instanceof Container container) { result.addAll(components(container, type)); }
        }
        return result;
    }

    private static void snapshot(JFrame frame, String name) {
        // Render komponen aplikasi sendiri, bukan otomasi desktop atau tangkapan aplikasi lain.
        try {
            frame.validate(); var root = frame.getRootPane(); BufferedImage image = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics(); try { root.printAll(graphics); } finally { graphics.dispose(); }
            Path directory = Path.of("target", "gui-smoke"); Files.createDirectories(directory); ImageIO.write(image, "png", directory.resolve(name).toFile());
        } catch (java.io.IOException exception) { throw new java.io.UncheckedIOException(exception); }
    }
}
