package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.controller.InventoryController.SalePreview;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.HistoryService;
import id.ac.unsil.freshstock.service.SmartInventoryService.BatchView;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import javax.swing.*;

/** Daftar batch dan tiga transaksi stok melalui controller, tanpa perubahan saldo lokal. */
public final class StockPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Tanggal input menggunakan dd-MM-yyyy.");
    private final JLabel lastReceipt = UiSupport.muted("Belum ada transaksi pada sesi halaman ini.");
    private final JTabbedPane tabs = new JTabbedPane();

    private final JComboBox<UiSupport.Option<FoodProduct>> filterProduct = new JComboBox<>();
    private final JComboBox<UiSupport.Option<BatchStatus>> filterStatus = UiSupport.enumFilter(BatchStatus.values(), "Semua status");
    private final JTextField search = UiSupport.field();
    private final DataTable<BatchView> table = new DataTable<BatchView>(
            "ID", "SKU", "Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Jumlah", "Aktual", "Syarat", "Status", "Harga pokok")
            .widths(60, 90, 160, 105, 110, 85, 80, 90, 90, 115, 110);
    private transient List<BatchView> batches = List.of();
    private transient List<BatchView> allBatches = List.of();

    private final JComboBox<UiSupport.Option<FoodProduct>> incomingProduct = new JComboBox<>();
    private final JComboBox<UiSupport.Option<FoodProduct>> saleProduct = new JComboBox<>();
    private final JTextField code = UiSupport.field();
    private final JTextField expiry = UiSupport.field();
    private final JTextField cost = UiSupport.field();
    private final JComboBox<StorageType> storage = new JComboBox<>(StorageType.values());
    private final JLabel incomingRequirement = UiSupport.muted("Syarat penyimpanan produk: —");
    private final JLabel incomingWarning = UiSupport.muted("Pilih produk untuk melihat kesesuaian penyimpanan.");
    private final JPanel incomingWarningBanner;

    // Urutan JSpinner dipertahankan: incomingQuantity (0), saleQuantity (1), disposalQuantity (2).
    private final JSpinner incomingQuantity = UiSupport.quantitySpinner();
    private final JSpinner saleQuantity = UiSupport.quantitySpinner();
    private final JSpinner disposalQuantity = UiSupport.quantitySpinner();

    private final JComboBox<UiSupport.Option<BatchView>> disposalBatch = new JComboBox<>();
    private final JLabel disposalInfo = UiSupport.muted("Pilih batch kedaluwarsa atau karantina untuk melihat nilai pokok.");
    private final DataTable<HistoryService.DetailView> allocation = new DataTable<HistoryService.DetailView>(
            "Batch", "Kedaluwarsa", "Jumlah", "Harga pokok", "Harga akhir", "Diskon (%)", "Subtotal")
            .widths(105, 110, 80, 110, 110, 90, 120);
    private final JLabel total = new JLabel("Buat preview untuk melihat alokasi dan nominal.");
    private final JButton confirmSale = UiSupport.button("Konfirmasi penjualan", true);
    private transient SalePreview preview;
    private long previewRequest;
    private boolean loadingOptions;

    public StockPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        incomingWarningBanner = UiSupport.banner(incomingWarning, UiSupport.MUTED, UiSupport.SURFACE_ALT, UiSupport.BORDER);

        JButton refresh = UiSupport.button("Muat ulang", false);
        refresh.addActionListener(event -> refresh());

        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);
        top.add(UiSupport.pageHeader("Stok & Transaksi", "Kelola persediaan per batch dan catat stok masuk, penjualan FEFO, serta disposal", refresh), BorderLayout.NORTH);
        top.add(UiSupport.banner(lastReceipt, UiSupport.PRIMARY, UiSupport.PRIMARY_SOFT, UiSupport.BORDER), BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        tabs.addTab("Daftar batch", batchPage());
        tabs.addTab("Stok masuk", incomingPage());
        tabs.addTab("Penjualan", salePage());
        tabs.addTab("Disposal", disposalPage());
        add(tabs, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        confirmSale.setEnabled(false);
        confirmSale.setName("confirmSale");
        saleProduct.addActionListener(event -> clearPreview());
        saleQuantity.addChangeListener(event -> clearPreview());
        filterProduct.addActionListener(event -> { if (!loadingOptions) { context.scheduleRefresh(this, this::refresh); } });
        filterStatus.addActionListener(event -> { if (!loadingOptions) { context.scheduleRefresh(this, this::refresh); } });
        UiSupport.onTextChange(search, this::filterTable);

        incomingProduct.addActionListener(event -> {
            if (!loadingOptions) { syncIncomingStorageDefault(); }
            updateIncomingStorageState();
        });
        storage.addActionListener(event -> updateIncomingStorageState());
        disposalBatch.addActionListener(event -> updateDisposalPreview());
        disposalQuantity.addChangeListener(event -> updateDisposalPreview());
    }

    private JPanel batchPage() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(UiSupport.padding(16));
        JPanel filters = new JPanel(new GridLayout(1, 3, 12, 0));
        filters.setOpaque(false);
        filters.add(UiSupport.labeled("Produk", filterProduct));
        filters.add(UiSupport.labeled("Status", filterStatus));
        filters.add(UiSupport.labeled("Cari kode batch / produk", search));

        JButton goIncoming = UiSupport.button("Catat stok masuk", true);
        JButton goSale = UiSupport.button("Buat penjualan", false);
        JButton goDispose = UiSupport.button("Buang batch terpilih", false);
        goIncoming.addActionListener(event -> tabs.setSelectedIndex(1));
        goSale.addActionListener(event -> tabs.setSelectedIndex(2));
        goDispose.addActionListener(event -> jumpToDisposalForSelected());

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(filters, BorderLayout.NORTH);
        top.add(UiSupport.actions(goIncoming, goSale, goDispose), BorderLayout.SOUTH);

        panel.add(top, BorderLayout.NORTH);
        panel.add(table, BorderLayout.CENTER);
        return panel;
    }

    private JPanel incomingPage() {
        code.setToolTipText("Contoh: B-2026-01 (unik per produk)");
        expiry.setToolTipText("Format dd-MM-yyyy, harus setelah hari ini");
        cost.setToolTipText("Rupiah utuh tanpa titik/koma, contoh: 12000");

        FormPanel form = new FormPanel();
        form.field("Produk aktif", incomingProduct);
        form.field("Syarat penyimpanan", incomingRequirement);
        form.field("Kode batch", code);
        form.field("Kedaluwarsa (dd-MM-yyyy)", expiry);
        form.field("Penyimpanan aktual", storage);
        form.field("Jumlah masuk", incomingQuantity);
        form.field("Harga pokok / unit (rupiah)", cost);

        JButton save = UiSupport.button("Simpan stok masuk", true);
        save.addActionListener(event -> context.form(this, () -> {
            FoodProduct selected = UiSupport.product(incomingProduct);
            long id = selected.getId();
            String batchCode = code.getText();
            LocalDate date = UiSupport.date(expiry.getText(), "Kedaluwarsa", false);
            StorageType actual = (StorageType) storage.getSelectedItem();
            int qty = UiSupport.quantity(incomingQuantity);
            BigDecimal amount = UiSupport.amount(cost.getText(), "Harga pokok");
            if (actual != selected.getRequiredStorage() && !context.confirm(this,
                    "Penyimpanan aktual (" + actual + ") berbeda dari syarat produk (" + selected.getRequiredStorage()
                            + ").\nBatch akan dicatat sebagai KARANTINA dan tidak bisa dijual. Lanjutkan?")) {
                return;
            }
            context.run(this, status, () -> context.inventory.receiveStock(id, batchCode, date, actual, qty, amount), value -> {
                code.setText("");
                expiry.setText("");
                cost.setText("");
                boolean quarantined = actual != selected.getRequiredStorage();
                String summary = "Stok masuk tersimpan (Transaksi #" + value.id() + "): "
                        + value.quantity() + " unit " + value.productName()
                        + (quarantined ? " [KARANTINA]" : " [LAYAK JUAL]");
                lastReceipt.setText(summary);
                context.info(this, summary);
                refresh();
            });
        }));

        JPanel contents = new JPanel(new BorderLayout(0, 14));
        contents.setBorder(UiSupport.padding(16));
        contents.add(form, BorderLayout.NORTH);
        contents.add(incomingWarningBanner, BorderLayout.CENTER);
        contents.add(UiSupport.actions(save), BorderLayout.SOUTH);
        return scrollForm(contents);
    }

    private JPanel salePage() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(UiSupport.padding(16));
        FormPanel form = new FormPanel();
        form.field("Produk aktif", saleProduct);
        form.field("Jumlah penjualan", saleQuantity);

        JButton calculate = UiSupport.button("Preview FEFO", false);
        calculate.setName("previewSale");
        calculate.addActionListener(event -> context.form(this, () -> {
            long id = UiSupport.product(saleProduct).getId();
            int qty = UiSupport.quantity(saleQuantity);
            clearPreview();
            long request = previewRequest;
            context.run(this, status, () -> context.inventory.previewSale(id, qty), value -> {
                if (request != previewRequest) { return; }
                preview = value;
                allocation.setRows(value.details(), detail -> new Object[]{
                        detail.batchCode(), detail.expiryDate(), detail.quantity(),
                        detail.unitCost(), detail.unitSalePrice(), detail.discountPercent(), detail.subtotal()});
                total.setText("Total penjualan (" + value.details().size() + " batch FEFO): " + UiSupport.money(value.totalSale()));
                confirmSale.setEnabled(true);
            }, this::clearPreview);
        }));

        confirmSale.addActionListener(event -> context.form(this, () -> {
            long id = UiSupport.product(saleProduct).getId();
            int qty = UiSupport.quantity(saleQuantity);
            if (preview == null || preview.productId() != id || preview.quantity() != qty) {
                clearPreview();
                context.error(this, "Buat preview baru setelah mengubah produk/jumlah.");
                return;
            }
            if (!context.confirm(this, "Catat penjualan " + qty + " unit dengan total " + UiSupport.money(preview.totalSale()) + "?")) { return; }
            confirmSale.setEnabled(false);
            context.run(this, status, () -> context.inventory.sell(id, qty), value -> {
                clearPreview();
                String summary = "Penjualan tersimpan (Transaksi #" + value.id() + "): "
                        + value.quantity() + " unit " + value.productName()
                        + " • Total " + UiSupport.money(value.totalSale());
                lastReceipt.setText(summary);
                context.info(this, summary);
                refresh();
            }, this::clearPreview);
        }));

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(form, BorderLayout.NORTH);
        top.add(UiSupport.actions(calculate, confirmSale), BorderLayout.SOUTH);

        panel.add(top, BorderLayout.NORTH);
        panel.add(UiSupport.card("Alokasi batch dan diskon otomatis (FEFO)", allocation), BorderLayout.CENTER);

        total.setForeground(UiSupport.PRIMARY);
        total.setFont(total.getFont().deriveFont(Font.BOLD, 16f));
        panel.add(UiSupport.banner(total, UiSupport.PRIMARY, UiSupport.PRIMARY_SOFT, UiSupport.BORDER), BorderLayout.SOUTH);
        return scrollForm(panel);
    }

    private JPanel disposalPage() {
        FormPanel form = new FormPanel();
        form.field("Batch kedaluwarsa / karantina", disposalBatch);
        form.field("Jumlah dibuang", disposalQuantity);

        JButton dispose = UiSupport.button("Catat disposal", true);
        dispose.addActionListener(event -> context.form(this, () -> {
            BatchView batch = UiSupport.selected(disposalBatch);
            if (batch == null) {
                context.error(this, "Tidak ada batch kedaluwarsa atau karantina yang tersedia.");
                return;
            }
            int qty = UiSupport.quantity(disposalQuantity);
            BigDecimal estimatedValue = batch.unitCost().multiply(BigDecimal.valueOf(qty));
            if (!context.confirm(this, "Buang " + qty + " unit dari batch “" + batch.batchCode()
                    + "”?\nNilai pokok historis yang dicatat: " + UiSupport.money(estimatedValue)
                    + ".\nDisposal menurunkan stok fisik dan tidak menghasilkan pendapatan.")) {
                return;
            }
            context.run(this, status, () -> context.inventory.dispose(batch.id(), qty), value -> {
                clearPreview();
                String summary = "Disposal tersimpan (Transaksi #" + value.id() + "): "
                        + value.quantity() + " unit " + value.productName()
                        + " • Nilai pokok tercatat: " + UiSupport.money(value.totalCost());
                lastReceipt.setText(summary);
                context.info(this, summary);
                refresh();
            });
        }));

        JPanel contents = new JPanel(new BorderLayout(0, 14));
        contents.setBorder(UiSupport.padding(16));
        contents.add(form, BorderLayout.NORTH);
        contents.add(UiSupport.banner(disposalInfo, UiSupport.WARNING, UiSupport.WARNING_SOFT, UiSupport.BORDER), BorderLayout.CENTER);
        contents.add(UiSupport.actions(dispose), BorderLayout.SOUTH);
        return scrollForm(contents);
    }

    private static JPanel scrollForm(JPanel form) {
        ScrollContent content = new ScrollContent(new BorderLayout());
        content.add(form, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(scroll);
        return wrapper;
    }

    private record StockData(List<FoodProduct> products, List<BatchView> filteredBatches, List<BatchView> allBatches) { }

    @Override public void refresh() {
        clearPreview();
        FoodProduct filter = UiSupport.selected(filterProduct);
        Long id = filter == null ? null : filter.getId();
        BatchStatus state = UiSupport.selected(filterStatus);
        clearLoadedData();
        context.run(this, status, () -> {
            var products = context.products.loadProducts();
            if (!products.success()) { return UiContext.<StockData>failure(products); }
            var filteredResult = context.inventory.loadBatches(id, state);
            if (!filteredResult.success()) { return UiContext.<StockData>failure(filteredResult); }
            List<BatchView> all = (id == null && state == null)
                    ? filteredResult.data()
                    : context.inventory.loadBatches(null, null).data();
            if (all == null) { all = filteredResult.data(); }
            return ControllerResult.success(new StockData(products.data(), filteredResult.data(), all));
        }, values -> {
            loadingOptions = true;
            try {
                UiSupport.productOptions(filterProduct, values.products(), true);
                var active = values.products().stream().filter(FoodProduct::isActive).toList();
                UiSupport.productOptions(incomingProduct, active, false);
                UiSupport.productOptions(saleProduct, active, false);
                syncIncomingStorageDefault();
            } finally {
                loadingOptions = false;
            }
            updateIncomingStorageState();
            batches = values.filteredBatches();
            allBatches = values.allBatches();
            filterTable();
            populateDisposalOptions();
        }, this::clearLoadedData);
    }

    private void clearLoadedData() {
        batches = List.of();
        allBatches = List.of();
        table.setRows(List.of(), value -> new Object[0]);
        disposalBatch.removeAllItems();
        updateDisposalPreview();
    }

    private void populateDisposalOptions() {
        BatchView old = UiSupport.selected(disposalBatch);
        Long oldId = old == null ? null : old.id();
        disposalBatch.removeAllItems();
        for (BatchView batch : allBatches) {
            if (batch.quantity() > 0 && (batch.status() == BatchStatus.KEDALUWARSA || batch.status() == BatchStatus.KARANTINA)) {
                disposalBatch.addItem(new UiSupport.Option<>(batch,
                        batch.sku() + " / " + batch.batchCode() + " · " + batch.status() + " · sisa " + batch.quantity()));
                if (oldId != null && batch.id() == oldId) {
                    disposalBatch.setSelectedIndex(disposalBatch.getItemCount() - 1);
                }
            }
        }
        updateDisposalPreview();
    }

    private void jumpToDisposalForSelected() {
        table.selected().ifPresentOrElse(selected -> {
            if (selected.quantity() <= 0 || (selected.status() != BatchStatus.KEDALUWARSA && selected.status() != BatchStatus.KARANTINA)) {
                context.error(this, "Hanya batch berstatus KEDALUWARSA atau KARANTINA dengan stok > 0 yang dapat dibuang.");
                return;
            }
            for (int index = 0; index < disposalBatch.getItemCount(); index++) {
                BatchView item = disposalBatch.getItemAt(index).value();
                if (item != null && item.id() == selected.id()) {
                    disposalBatch.setSelectedIndex(index);
                    tabs.setSelectedIndex(3);
                    return;
                }
            }
            context.error(this, "Batch tidak ditemukan pada daftar disposal.");
        }, () -> context.error(this, "Pilih batch terlebih dahulu pada tabel."));
    }

    private void syncIncomingStorageDefault() {
        FoodProduct selected = UiSupport.selected(incomingProduct);
        if (selected != null) {
            storage.setSelectedItem(selected.getRequiredStorage());
        }
    }

    private void updateIncomingStorageState() {
        FoodProduct selected = UiSupport.selected(incomingProduct);
        StorageType actual = (StorageType) storage.getSelectedItem();
        if (selected == null) {
            incomingRequirement.setText("Tidak ada produk aktif yang dipilih.");
            incomingWarning.setText("Tambahkan produk aktif terlebih dahulu.");
            incomingWarningBanner.setBackground(UiSupport.SURFACE_ALT);
            incomingWarning.setForeground(UiSupport.MUTED);
            return;
        }
        incomingRequirement.setText(UiSupport.storageDescription(selected.getRequiredStorage()));
        if (actual == selected.getRequiredStorage()) {
            incomingWarning.setText("<html>Penyimpanan aktual sesuai syarat produk. Batch akan berstatus layak jual (selama kedaluwarsa &gt; hari ini).</html>");
            incomingWarning.setForeground(UiSupport.PRIMARY);
            incomingWarningBanner.setBackground(UiSupport.PRIMARY_SOFT);
        } else {
            incomingWarning.setText("<html><b>Perhatian karantina:</b> penyimpanan aktual (" + actual
                    + ") berbeda dari syarat produk (" + selected.getRequiredStorage()
                    + "). Batch akan dicatat sebagai <b>KARANTINA</b> dan tidak dapat dijual.</html>");
            incomingWarning.setForeground(UiSupport.WARNING);
            incomingWarningBanner.setBackground(UiSupport.WARNING_SOFT);
        }
    }

    private void updateDisposalPreview() {
        BatchView selected = UiSupport.selected(disposalBatch);
        if (selected == null) {
            disposalInfo.setText("Tidak ada batch kedaluwarsa atau karantina yang perlu dibuang saat ini.");
            return;
        }
        int qty;
        try {
            qty = UiSupport.quantity(disposalQuantity);
        } catch (RuntimeException exception) {
            disposalInfo.setText("<html>Batch <b>" + selected.batchCode() + "</b> (" + selected.status()
                    + ") · Saldo: " + selected.quantity() + " · Harga pokok/unit: " + UiSupport.money(selected.unitCost())
                    + "<br>Masukkan jumlah bilangan bulat positif untuk melihat estimasi nilai disposal.</html>");
            return;
        }
        BigDecimal totalCost = selected.unitCost().multiply(BigDecimal.valueOf(qty));
        disposalInfo.setText("<html>Batch <b>" + selected.sku() + " / " + selected.batchCode() + "</b> (" + selected.status()
                + ") · Saldo tersedia: <b>" + selected.quantity() + "</b> · Harga pokok/unit: " + UiSupport.money(selected.unitCost())
                + "<br>Estimasi nilai pokok disposal (" + qty + " unit): <b>" + UiSupport.money(totalCost) + "</b> (tanpa pendapatan penjualan).</html>");
    }

    private void filterTable() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        table.setRows(batches.stream()
                        .filter(value -> (value.batchCode() + " " + value.sku() + " " + value.productName())
                                .toLowerCase(Locale.ROOT).contains(query))
                        .toList(),
                value -> new Object[]{
                        value.id(), value.sku(), value.productName(), value.batchCode(), value.expiryDate(),
                        value.daysRemaining(), value.quantity(), value.actualStorage(), value.requiredStorage(),
                        value.status(), value.unitCost()});
    }

    private void clearPreview() {
        previewRequest++;
        preview = null;
        confirmSale.setEnabled(false);
        allocation.setRows(List.of(), value -> new Object[0]);
        total.setText("Buat preview untuk melihat alokasi dan nominal.");
    }

    @Override public void onHide() { clearPreview(); }
}
