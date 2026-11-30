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
import javax.swing.*;

/** Daftar batch dan tiga transaksi stok melalui controller, tanpa perubahan saldo lokal. */
public final class StockPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Tanggal input menggunakan dd-MM-yyyy.");
    private final JComboBox<UiSupport.Option<FoodProduct>> filterProduct = new JComboBox<>();
    private final JComboBox<UiSupport.Option<BatchStatus>> filterStatus = UiSupport.enumFilter(BatchStatus.values(), "Semua status");
    private final JTextField search = UiSupport.field();
    private final DataTable<BatchView> table = new DataTable<>("ID", "SKU", "Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Jumlah", "Aktual", "Syarat", "Status", "Harga pokok");
    private transient List<BatchView> batches = List.of();
    private final JComboBox<UiSupport.Option<FoodProduct>> incomingProduct = new JComboBox<>(), saleProduct = new JComboBox<>();
    private final JTextField code = UiSupport.field(), expiry = UiSupport.field(), cost = UiSupport.field();
    private final JComboBox<StorageType> storage = new JComboBox<>(StorageType.values());
    private final JSpinner incomingQuantity = UiSupport.quantitySpinner(), saleQuantity = UiSupport.quantitySpinner(), disposalQuantity = UiSupport.quantitySpinner();
    private final JComboBox<UiSupport.Option<BatchView>> disposalBatch = new JComboBox<>();
    private final DataTable<HistoryService.DetailView> allocation = new DataTable<>("Batch", "Kedaluwarsa", "Jumlah", "Harga pokok", "Harga akhir", "Diskon (%)", "Subtotal");
    private final JLabel total = new JLabel("Buat preview untuk melihat alokasi dan nominal.");
    private final JButton confirmSale = UiSupport.button("Konfirmasi penjualan", true);
    private transient SalePreview preview;
    private long previewRequest;
    private boolean loadingOptions;

    public StockPanel(UiContext context) {
        super(new BorderLayout(0, 16)); this.context = context; setBorder(UiSupport.padding(24));
        JButton refresh = UiSupport.button("Muat ulang", false); refresh.addActionListener(event -> refresh());
        add(UiSupport.pageHeader("Stok & Transaksi", "Kelola persediaan per batch dan catat setiap pergerakan stok", refresh), BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane(); tabs.addTab("Daftar batch", batchPage()); tabs.addTab("Stok masuk", incomingPage());
        tabs.addTab("Penjualan", salePage()); tabs.addTab("Disposal", disposalPage()); add(tabs); add(status, BorderLayout.SOUTH);
        confirmSale.setEnabled(false); confirmSale.setName("confirmSale");
        saleProduct.addActionListener(event -> clearPreview()); saleQuantity.addChangeListener(event -> clearPreview());
        filterProduct.addActionListener(event -> { if (!loadingOptions) { refresh(); } });
        filterStatus.addActionListener(event -> { if (!loadingOptions) { refresh(); } });
        UiSupport.onTextChange(search, this::filterTable);
    }

    private JPanel batchPage() {
        JPanel panel = new JPanel(new BorderLayout(0, 16)); panel.setBorder(UiSupport.padding(16));
        JPanel filters = new JPanel(new GridLayout(1, 3, 12, 0));
        filters.add(UiSupport.labeled("Produk", filterProduct)); filters.add(UiSupport.labeled("Status", filterStatus)); filters.add(UiSupport.labeled("Cari kode batch / produk", search));
        panel.add(filters, BorderLayout.NORTH); panel.add(table); return panel;
    }

    private JPanel incomingPage() {
        FormPanel form = new FormPanel(); form.field("Produk aktif", incomingProduct); form.field("Kode batch", code);
        form.field("Kedaluwarsa (dd-MM-yyyy)", expiry); form.field("Penyimpanan aktual", storage); form.field("Jumlah masuk", incomingQuantity);
        form.field("Harga pokok / unit (angka rupiah)", cost);
        JButton save = UiSupport.button("Simpan stok masuk", true);
        save.addActionListener(event -> context.form(this, () -> {
            long id = UiSupport.product(incomingProduct).getId(); String batchCode = code.getText(); LocalDate date = UiSupport.date(expiry.getText(), "Kedaluwarsa", false);
            StorageType actual = (StorageType) storage.getSelectedItem(); int qty = UiSupport.quantity(incomingQuantity); BigDecimal amount = UiSupport.amount(cost.getText(), "Harga pokok");
            context.run(this, status, () -> context.inventory.receiveStock(id, batchCode, date, actual, qty, amount), value -> {
                code.setText(""); expiry.setText(""); cost.setText(""); refresh();
            });
        }));
        return transactionPage(form, "Syarat simpan berbeda akan dicatat sebagai karantina, bukan stok layak jual.", save);
    }

    private JPanel salePage() {
        JPanel panel = new JPanel(new BorderLayout(0, 16)); panel.setBorder(UiSupport.padding(16));
        FormPanel form = new FormPanel(); form.field("Produk aktif", saleProduct); form.field("Jumlah penjualan", saleQuantity);
        JButton calculate = UiSupport.button("Preview FEFO", false); calculate.setName("previewSale");
        calculate.addActionListener(event -> context.form(this, () -> {
            long id = UiSupport.product(saleProduct).getId(); int qty = UiSupport.quantity(saleQuantity); clearPreview(); long request = previewRequest;
            context.run(this, status, () -> context.inventory.previewSale(id, qty), value -> {
                if (request != previewRequest) { return; }
                preview = value;
                allocation.setRows(value.details(), detail -> new Object[]{detail.batchCode(), detail.expiryDate(), detail.quantity(), detail.unitCost(), detail.unitSalePrice(), detail.discountPercent(), detail.subtotal()});
                total.setText("Total penjualan: " + UiSupport.money(value.totalSale())); confirmSale.setEnabled(true);
            }, this::clearPreview);
        }));
        confirmSale.addActionListener(event -> context.form(this, () -> {
            long id = UiSupport.product(saleProduct).getId(); int qty = UiSupport.quantity(saleQuantity);
            if (preview == null || preview.productId() != id || preview.quantity() != qty) { clearPreview(); context.error(this, "Buat preview baru setelah mengubah produk/jumlah."); return; }
            if (!context.confirm(this, "Catat penjualan " + qty + " unit dengan total " + UiSupport.money(preview.totalSale()) + "?")) { return; }
            confirmSale.setEnabled(false);
            context.run(this, status, () -> context.inventory.sell(id, qty), value -> { clearPreview(); refresh(); }, this::clearPreview);
        }));
        JPanel top = new JPanel(new BorderLayout(0, 12)); top.add(form, BorderLayout.NORTH); top.add(UiSupport.actions(calculate, confirmSale), BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH); panel.add(UiSupport.card("Alokasi batch dan diskon", allocation));
        total.setForeground(UiSupport.PRIMARY); total.setFont(total.getFont().deriveFont(Font.BOLD, 17f)); panel.add(total, BorderLayout.SOUTH); return scrollForm(panel);
    }

    private JPanel disposalPage() {
        FormPanel form = new FormPanel(); form.field("Batch kedaluwarsa / karantina", disposalBatch); form.field("Jumlah dibuang", disposalQuantity);
        JButton dispose = UiSupport.button("Catat disposal", true);
        dispose.addActionListener(event -> context.form(this, () -> {
            BatchView batch = UiSupport.selected(disposalBatch);
            if (batch == null) { context.error(this, "Tidak ada batch kedaluwarsa atau karantina pada filter saat ini."); return; }
            int qty = UiSupport.quantity(disposalQuantity);
            if (!context.confirm(this, "Buang " + qty + " unit dari batch “" + batch.batchCode() + "”? Disposal tidak menghasilkan pendapatan.")) { return; }
            context.run(this, status, () -> context.inventory.dispose(batch.id(), qty), value -> { clearPreview(); refresh(); });
        }));
        return transactionPage(form, "Disposal hanya untuk batch kedaluwarsa atau karantina. Harga pokok disimpan dalam riwayat.", dispose);
    }

    private JPanel transactionPage(FormPanel form, String hint, JButton action) {
        JPanel contents = new JPanel(new BorderLayout(0, 16)); contents.setBorder(UiSupport.padding(16));
        JPanel top = new JPanel(new BorderLayout(0, 16)); top.add(form, BorderLayout.NORTH); top.add(UiSupport.muted("<html>" + hint + "</html>")); top.add(UiSupport.actions(action), BorderLayout.SOUTH);
        contents.add(top, BorderLayout.NORTH); return scrollForm(contents);
    }

    private static JPanel scrollForm(JPanel form) {
        ScrollContent content = new ScrollContent(new BorderLayout()); content.add(form, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(content); scroll.setBorder(null);
        JPanel wrapper = new JPanel(new BorderLayout()); wrapper.add(scroll); return wrapper;
    }

    private record StockData(List<FoodProduct> products, List<BatchView> batches) { }

    @Override public void refresh() {
        clearPreview(); FoodProduct filter = UiSupport.selected(filterProduct); Long id = filter == null ? null : filter.getId(); BatchStatus state = UiSupport.selected(filterStatus);
        table.setRows(List.of(), value -> new Object[0]);
        context.run(this, status, () -> {
            var products = context.products.loadProducts(); if (!products.success()) { return UiContext.<StockData>failure(products); }
            var batchResult = context.inventory.loadBatches(id, state); if (!batchResult.success()) { return UiContext.<StockData>failure(batchResult); }
            return ControllerResult.success(new StockData(products.data(), batchResult.data()));
        }, values -> {
            loadingOptions = true;
            try {
                UiSupport.productOptions(filterProduct, values.products(), true);
                var active = values.products().stream().filter(FoodProduct::isActive).toList();
                UiSupport.productOptions(incomingProduct, active, false); UiSupport.productOptions(saleProduct, active, false);
            } finally { loadingOptions = false; }
            batches = values.batches(); filterTable(); disposalBatch.removeAllItems();
            for (BatchView batch : batches) {
                if (batch.quantity() > 0 && (batch.status() == BatchStatus.KEDALUWARSA || batch.status() == BatchStatus.KARANTINA)) {
                    disposalBatch.addItem(new UiSupport.Option<>(batch, batch.sku() + " / " + batch.batchCode() + " · " + batch.status() + " · sisa " + batch.quantity()));
                }
            }
        });
    }

    private void filterTable() {
        String query = search.getText().strip().toLowerCase(java.util.Locale.ROOT);
        table.setRows(batches.stream().filter(value -> (value.batchCode() + " " + value.sku() + " " + value.productName()).toLowerCase(java.util.Locale.ROOT).contains(query)).toList(),
                value -> new Object[]{value.id(), value.sku(), value.productName(), value.batchCode(), value.expiryDate(), value.daysRemaining(), value.quantity(), value.actualStorage(), value.requiredStorage(), value.status(), value.unitCost()});
    }

    private void clearPreview() {
        previewRequest++; preview = null; confirmSale.setEnabled(false); allocation.setRows(List.of(), value -> new Object[0]); total.setText("Buat preview untuk melihat alokasi dan nominal.");
    }

    @Override public void onHide() { clearPreview(); }
}
