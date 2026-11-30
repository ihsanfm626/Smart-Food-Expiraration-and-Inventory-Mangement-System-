package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.SmartInventoryService;
import java.awt.*;
import java.util.List;
import javax.swing.*;

public final class SmartInventoryPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Rekomendasi berdasarkan persediaan aktual.");
    private final JLabel totals = UiSupport.muted("Memuat ringkasan…"), risk = new JLabel("—");
    private final JComboBox<UiSupport.Option<FoodProduct>> product = new JComboBox<>();
    private final JComboBox<UiSupport.Option<BatchStatus>> state = UiSupport.enumFilter(BatchStatus.values(), "Semua status");
    private boolean loading;
    private final DataTable<SmartInventoryService.BatchView> priority = new DataTable<>("SKU", "Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Jumlah", "Diskon (%)", "Harga akhir");
    private final DataTable<SmartInventoryService.BatchView> batches = new DataTable<>("SKU", "Batch", "Kedaluwarsa", "Sisa hari", "Status", "Jumlah", "Aktual", "Syarat", "Diskon (%)", "Harga akhir");
    private final DataTable<SmartInventoryService.RestockRecommendation> restock = new DataTable<>("SKU", "Produk", "Layak jual", "Minimum", "Target", "Rekomendasi");
    private final DataTable<SmartInventoryService.BatchView> losses = new DataTable<>("Produk", "Batch", "Kedaluwarsa", "Status", "Jumlah", "Harga pokok", "Potensi kerugian");

    public SmartInventoryPanel(UiContext context) {
        super(new BorderLayout(0, 16)); this.context = context; setBorder(UiSupport.padding(24));
        JButton refresh = UiSupport.button("Muat ulang", false); refresh.addActionListener(event -> refresh());
        JPanel top = new JPanel(new BorderLayout(0, 16)); top.add(UiSupport.pageHeader("Smart Inventory", "Prioritas FEFO, diskon, pengadaan, dan risiko kerugian", refresh), BorderLayout.NORTH);
        JPanel filters = new JPanel(new GridLayout(1, 2, 16, 0)); filters.add(UiSupport.labeled("Produk", product)); filters.add(UiSupport.labeled("Status daftar batch", state)); top.add(filters); top.add(totals, BorderLayout.SOUTH); add(top, BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane();
        ScrollContent expiry = new ScrollContent(new GridLayout(2, 1, 0, 16)); expiry.setBorder(UiSupport.padding(16));
        expiry.setPreferredSize(new Dimension(720, 620));
        expiry.add(UiSupport.card("Selling Priority · FEFO dan Dynamic Discount", priority)); expiry.add(UiSupport.card("Pemantauan kedaluwarsa dan penyimpanan", batches));
        JScrollPane expiryScroll = new JScrollPane(expiry); expiryScroll.setBorder(null);
        tabs.addTab("Prioritas & Diskon", expiryScroll); tabs.addTab("Restock", UiSupport.card("Rekomendasi pengadaan · tidak memesan otomatis", restock));
        JPanel riskPanel = new JPanel(new BorderLayout(0, 16)); riskPanel.setBorder(UiSupport.padding(16)); risk.setFont(risk.getFont().deriveFont(Font.BOLD, 24f)); risk.setForeground(UiSupport.DANGER);
        JPanel riskHeader = new JPanel(new BorderLayout(0, 8)); riskHeader.add(risk, BorderLayout.NORTH); riskHeader.add(UiSupport.muted("Estimasi nilai stok berisiko berdasarkan harga pokok; bukan kerugian aktual."));
        riskPanel.add(riskHeader, BorderLayout.NORTH); riskPanel.add(losses); tabs.addTab("Potensi Kerugian", riskPanel); add(tabs); add(status, BorderLayout.SOUTH);
        product.addActionListener(event -> { if (!loading) { refresh(); } }); state.addActionListener(event -> { if (!loading) { refresh(); } });
    }

    private record SmartData(List<FoodProduct> products, SmartInventoryService.SmartView view) { }

    @Override public void refresh() {
        FoodProduct selected = UiSupport.selected(product); Long id = selected == null ? null : selected.getId(); BatchStatus statusFilter = UiSupport.selected(state);
        priority.setRows(List.of(), value -> new Object[0]); batches.setRows(List.of(), value -> new Object[0]); restock.setRows(List.of(), value -> new Object[0]); losses.setRows(List.of(), value -> new Object[0]);
        context.run(this, status, () -> {
            var products = context.products.loadProducts(); if (!products.success()) { return UiContext.<SmartData>failure(products); }
            var view = context.inventory.loadSmartInventory(id, statusFilter); if (!view.success()) { return UiContext.<SmartData>failure(view); }
            return ControllerResult.success(new SmartData(products.data(), view.data()));
        }, data -> {
            loading = true; try { UiSupport.productOptions(product, data.products(), true); } finally { loading = false; }
            var view = data.view(); totals.setText("Stok fisik: " + view.physicalStock() + "  •  Layak jual: " + view.sellableStock() + "  •  Kedaluwarsa: " + view.expired().size() + " batch  •  Karantina: " + view.quarantined().size() + " batch");
            priority.setRows(view.prioritized(), value -> new Object[]{value.sku(), value.productName(), value.batchCode(), value.expiryDate(), value.daysRemaining(), value.quantity(), value.discountPercent(), value.discountedPrice().orElse(null)});
            batches.setRows(view.batches(), value -> new Object[]{value.sku(), value.batchCode(), value.expiryDate(), value.daysRemaining(), value.status(), value.quantity(), value.actualStorage(), value.requiredStorage(), value.discountPercent(), value.discountedPrice().<Object>map(amount -> amount).orElse("Tidak dapat dijual")});
            restock.setRows(view.restock(), value -> new Object[]{value.sku(), value.productName(), value.sellableStock(), value.minStock(), value.targetStock(), value.recommendedQuantity()});
            risk.setText(UiSupport.money(view.potentialLoss()));
            losses.setRows(view.batches().stream().filter(value -> value.potentialLoss().signum() > 0).toList(),
                    value -> new Object[]{value.productName(), value.batchCode(), value.expiryDate(), value.status(), value.quantity(), value.unitCost(), value.potentialLoss()});
        });
    }
}

