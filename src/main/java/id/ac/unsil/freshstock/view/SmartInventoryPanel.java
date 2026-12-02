package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.SmartInventoryService;
import id.ac.unsil.freshstock.service.SmartInventoryService.BatchView;
import java.awt.*;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

public final class SmartInventoryPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Rekomendasi berdasarkan persediaan aktual.");
    private final JLabel totals = UiSupport.muted("Memuat ringkasan…");
    private final JLabel risk = new JLabel("—");
    private final JComboBox<UiSupport.Option<FoodProduct>> product = new JComboBox<>();
    private final JComboBox<UiSupport.Option<BatchStatus>> state = UiSupport.enumFilter(BatchStatus.values(), "Semua status");
    private boolean loading;

    private final DataTable<BatchView> priority = new DataTable<BatchView>(
            "SKU", "Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Jumlah", "Diskon (%)", "Harga akhir")
            .widths(85, 165, 100, 110, 80, 75, 85, 115);
    private final DataTable<BatchView> batches = new DataTable<BatchView>(
            "SKU", "Batch", "Kedaluwarsa", "Sisa hari", "Status", "Jumlah", "Aktual", "Syarat", "Diskon (%)", "Harga akhir")
            .widths(85, 100, 110, 80, 110, 75, 85, 85, 85, 130);
    private final DataTable<SmartInventoryService.RestockRecommendation> restock = new DataTable<SmartInventoryService.RestockRecommendation>(
            "SKU", "Produk", "Layak jual", "Minimum", "Target", "Rekomendasi")
            .widths(95, 200, 95, 85, 85, 115);
    private final DataTable<BatchView> losses = new DataTable<BatchView>(
            "Produk", "Batch", "Kedaluwarsa", "Status", "Jumlah", "Harga pokok", "Potensi kerugian")
            .widths(175, 105, 110, 115, 80, 115, 130);

    public SmartInventoryPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        JButton refresh = UiSupport.button("Muat ulang", false);
        refresh.addActionListener(event -> refresh());

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(UiSupport.pageHeader("Smart Inventory", "Prioritas FEFO, diskon dinamis, rekomendasi restock, dan potensi kerugian", refresh), BorderLayout.NORTH);

        JPanel filters = new JPanel(new GridLayout(1, 2, 16, 0));
        filters.setOpaque(false);
        filters.add(UiSupport.labeled("Filter produk", product));
        filters.add(UiSupport.labeled("Filter status (khusus tabel pemantauan batch)", state));
        top.add(filters, BorderLayout.CENTER);
        top.add(UiSupport.banner(totals, UiSupport.TEXT, UiSupport.SURFACE, UiSupport.BORDER), BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        ScrollContent expiry = new ScrollContent(new GridLayout(2, 1, 0, 16));
        expiry.setBorder(UiSupport.padding(16));
        expiry.setPreferredSize(new Dimension(720, 620));
        expiry.add(UiSupport.card("Prioritas penjualan · FEFO dan Diskon Otomatis", priority));
        expiry.add(UiSupport.card("Pemantauan kedaluwarsa & penyimpanan (mengikuti filter status)", batches));
        JScrollPane expiryScroll = new JScrollPane(expiry);
        expiryScroll.setBorder(null);

        tabs.addTab("Prioritas & Diskon", expiryScroll);
        tabs.addTab("Restock", UiSupport.card("Rekomendasi pengadaan · tidak memesan otomatis", restock));

        JPanel riskPanel = new JPanel(new BorderLayout(0, 12));
        riskPanel.setBorder(UiSupport.padding(12));
        risk.setFont(risk.getFont().deriveFont(Font.BOLD, 20f));
        risk.setForeground(UiSupport.DANGER);
        JPanel riskHeader = new JPanel(new BorderLayout(0, 4));
        riskHeader.setBackground(UiSupport.DANGER_SOFT);
        riskHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiSupport.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));
        riskHeader.add(risk, BorderLayout.NORTH);
        riskHeader.add(UiSupport.muted("Estimasi nilai stok berisiko (sisa ≤ 7 hari atau karantina) untuk produk terpilih, dihitung dari harga pokok."), BorderLayout.SOUTH);
        riskPanel.add(riskHeader, BorderLayout.NORTH);
        riskPanel.add(UiSupport.card("Rincian seluruh batch berisiko", losses), BorderLayout.CENTER);
        ScrollContent riskScrollContent = new ScrollContent(new BorderLayout());
        riskScrollContent.add(riskPanel, BorderLayout.CENTER);
        JScrollPane riskScroll = new JScrollPane(riskScrollContent);
        riskScroll.setBorder(null);

        tabs.addTab("Potensi Kerugian", riskScroll);
        add(tabs, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        product.addActionListener(event -> { if (!loading) { context.scheduleRefresh(this, this::refresh); } });
        state.addActionListener(event -> { if (!loading) { context.scheduleRefresh(this, this::refresh); } });
    }

    private record SmartData(List<FoodProduct> products, SmartInventoryService.SmartView view) { }

    @Override public void refresh() {
        FoodProduct selected = UiSupport.selected(product);
        Long id = selected == null ? null : selected.getId();
        BatchStatus statusFilter = UiSupport.selected(state);
        resetDisplay();
        context.run(this, status, () -> {
            var products = context.products.loadProducts();
            if (!products.success()) { return UiContext.<SmartData>failure(products); }
            var view = context.inventory.loadSmartInventory(id, statusFilter);
            if (!view.success()) { return UiContext.<SmartData>failure(view); }
            return ControllerResult.success(new SmartData(products.data(), view.data()));
        }, data -> {
            loading = true;
            try { UiSupport.productOptions(product, data.products(), true); }
            finally { loading = false; }

            var view = data.view();
            totals.setText("<html>Stok fisik: <b>" + view.physicalStock()
                    + "</b>  •  Layak jual: <b>" + view.sellableStock()
                    + "</b>  •  Kedaluwarsa: <b>" + view.expired().size()
                    + " batch</b>  •  Karantina: <b>" + view.quarantined().size() + " batch</b></html>");
            priority.setRows(view.prioritized(), value -> new Object[]{
                    value.sku(), value.productName(), value.batchCode(), value.expiryDate(),
                    value.daysRemaining(), value.quantity(), value.discountPercent(), value.discountedPrice().orElse(null)});
            batches.setRows(view.batches(), value -> new Object[]{
                    value.sku(), value.batchCode(), value.expiryDate(), value.daysRemaining(), value.status(),
                    value.quantity(), value.actualStorage(), value.requiredStorage(), value.discountPercent(),
                    value.discountedPrice().<Object>map(amount -> amount).orElse("Tidak dapat dijual")});
            restock.setRows(view.restock(), value -> new Object[]{
                    value.sku(), value.productName(), value.sellableStock(), value.minStock(),
                    value.targetStock(), value.recommendedQuantity()});

            risk.setText("Total Potensi Kerugian: " + UiSupport.money(view.potentialLoss()));
            List<BatchView> allAtRisk = collectAtRiskBatches(view);
            losses.setRows(allAtRisk, value -> new Object[]{
                    value.productName(), value.batchCode(), value.expiryDate(), value.status(),
                    value.quantity(), value.unitCost(), value.potentialLoss()});
        }, () -> {
            resetDisplay();
            totals.setText("Gagal memuat data Smart Inventory. Klik Muat ulang untuk mencoba kembali.");
        });
    }

    private static List<BatchView> collectAtRiskBatches(SmartInventoryService.SmartView view) {
        Map<Long, BatchView> byId = new LinkedHashMap<>();
        for (BatchView batch : view.expired()) { if (batch.potentialLoss().signum() > 0) { byId.putIfAbsent(batch.id(), batch); } }
        for (BatchView batch : view.quarantined()) { if (batch.potentialLoss().signum() > 0) { byId.putIfAbsent(batch.id(), batch); } }
        for (BatchView batch : view.nearExpiry()) { if (batch.potentialLoss().signum() > 0) { byId.putIfAbsent(batch.id(), batch); } }
        return byId.values().stream()
                .sorted(Comparator.comparing(BatchView::expiryDate).thenComparingLong(BatchView::id))
                .toList();
    }

    private void resetDisplay() {
        priority.setRows(List.of(), value -> new Object[0]);
        batches.setRows(List.of(), value -> new Object[0]);
        restock.setRows(List.of(), value -> new Object[0]);
        losses.setRows(List.of(), value -> new Object[0]);
        totals.setText("Memuat ringkasan persediaan…");
        risk.setText("—");
    }
}

