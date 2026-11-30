package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.service.*;
import java.awt.*;
import javax.swing.*;

public final class DashboardPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Memuat dashboard…");
    private final JLabel[] values = new JLabel[6];
    private final JLabel transactions = UiSupport.muted("Belum ada ringkasan transaksi.");
    private final JPanel batchStates = new JPanel(new GridLayout(0, 4, 8, 8));
    private final JLabel[] batchCounts = new JLabel[id.ac.unsil.freshstock.model.BatchStatus.values().length];
    private final DataTable<SmartInventoryService.BatchView> priority = new DataTable<>("Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Status", "Jumlah", "Harga diskon");
    private final DataTable<SmartInventoryService.RestockRecommendation> restock = new DataTable<>("SKU", "Produk", "Stok layak jual", "Minimum", "Target", "Rekomendasi");
    private final DataTable<HistoryService.TransactionView> history = new DataTable<>("Waktu", "Tipe", "Produk", "Admin", "Jumlah", "Penjualan");

    public DashboardPanel(UiContext context) {
        super(new BorderLayout(0, 16)); this.context = context; setBorder(UiSupport.padding(24));
        JButton refresh = UiSupport.button("Muat ulang", false); refresh.addActionListener(event -> refresh());
        add(UiSupport.pageHeader("Dashboard", "Ringkasan persediaan dan risiko makanan", refresh), BorderLayout.NORTH);
        JPanel cards = new JPanel(new GridLayout(2, 3, 16, 16));
        String[] headings = {"Produk aktif", "Kategori", "Stok fisik", "Stok layak jual", "Produk mendekati<br>kedaluwarsa", "Potensi kerugian"};
        for (int index = 0; index < headings.length; index++) {
            values[index] = new JLabel("—"); values[index].setFont(values[index].getFont().deriveFont(Font.BOLD, 20f));
            values[index].setForeground(index == 5 ? UiSupport.DANGER : UiSupport.PRIMARY);
            JPanel card = UiSupport.card("<html>" + headings[index] + "</html>", values[index]);
            card.setMinimumSize(new Dimension(0, 100)); cards.add(card);
        }
        cards.setPreferredSize(new Dimension(720, 220));
        for (var state : id.ac.unsil.freshstock.model.BatchStatus.values()) {
            JLabel label = UiSupport.muted(state + ": —"); batchCounts[state.ordinal()] = label; batchStates.add(label);
        }
        ScrollContent body = new ScrollContent(null); body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        JComponent[] sections = {cards, batchStates, UiSupport.card("Prioritas penjualan · FEFO", priority),
                UiSupport.card("Produk perlu restock", restock), UiSupport.card("Riwayat transaksi terbaru", history), transactions};
        for (int index = 0; index < sections.length; index++) {
            sections[index].setAlignmentX(Component.LEFT_ALIGNMENT);
            sections[index].setMaximumSize(new Dimension(Integer.MAX_VALUE, sections[index].getPreferredSize().height));
            body.add(sections[index]); body.add(Box.createVerticalStrut(16));
        }
        JScrollPane scroll = new JScrollPane(body); scroll.setBorder(null); scroll.getVerticalScrollBar().setUnitIncrement(18); add(scroll);
        add(status, BorderLayout.SOUTH);
    }

    @Override public void refresh() {
        priority.setRows(java.util.List.of(), value -> new Object[0]); restock.setRows(java.util.List.of(), value -> new Object[0]);
        history.setRows(java.util.List.of(), value -> new Object[0]);
        for (JLabel value : values) { value.setText("—"); }
        context.run(this, status, context.inventory::loadDashboard, view -> {
            values[0].setText(view.activeProductCount() + " / " + view.productCount()); values[1].setText(Long.toString(view.categoryCount()));
            values[2].setText(Long.toString(view.physicalStock())); values[3].setText(Long.toString(view.sellableStock()));
            values[4].setText(Integer.toString(view.nearExpiryProducts().size())); values[5].setText(UiSupport.money(view.potentialLoss()));
            for (JLabel value : values) { value.setToolTipText(value.getText()); }
            for (var state : id.ac.unsil.freshstock.model.BatchStatus.values()) {
                batchCounts[state.ordinal()].setText(state + ": " + view.batchStatusCounts().getOrDefault(state, 0L));
            }
            priority.setRows(view.prioritized(), batch -> new Object[]{batch.productName(), batch.batchCode(), batch.expiryDate(), batch.daysRemaining(), batch.status(), batch.quantity(), batch.discountedPrice().orElse(null)});
            restock.setRows(view.restock(), item -> new Object[]{item.sku(), item.productName(), item.sellableStock(), item.minStock(), item.targetStock(), item.recommendedQuantity()});
            history.setRows(view.transactions(), item -> new Object[]{item.createdAt(), item.type(), item.productName(), item.adminUsername(), item.quantity(), item.totalSale()});
            transactions.setText("<html>Transaksi: " + view.transactionSummary().transactionCount() + "  •  Penjualan: "
                    + UiSupport.money(view.transactionSummary().totalSale()) + "  •  Biaya disposal: " + UiSupport.money(view.transactionSummary().disposalCost()) + "</html>");
        });
    }
}
