package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.model.BatchStatus;
import id.ac.unsil.freshstock.service.*;
import java.awt.*;
import javax.swing.*;

public final class DashboardPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Memuat dashboard…");
    private final JLabel[] values = new JLabel[6];
    private final JLabel transactions = UiSupport.muted("Belum ada ringkasan transaksi.");
    private final JLabel[] batchCounts = new JLabel[BatchStatus.values().length];
    private final DataTable<SmartInventoryService.BatchView> priority = new DataTable<SmartInventoryService.BatchView>("Produk", "Batch", "Kedaluwarsa", "Sisa hari", "Status", "Jumlah", "Harga diskon")
            .widths(170, 100, 115, 85, 115, 80, 120);
    private final DataTable<SmartInventoryService.RestockRecommendation> restock = new DataTable<SmartInventoryService.RestockRecommendation>("SKU", "Produk", "Stok layak jual", "Minimum", "Target", "Rekomendasi")
            .widths(95, 190, 115, 85, 85, 110);
    private final DataTable<HistoryService.TransactionView> history = new DataTable<HistoryService.TransactionView>("Waktu", "Tipe", "Produk", "Admin", "Jumlah", "Penjualan")
            .widths(135, 90, 180, 115, 85, 125);

    public DashboardPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        JButton refresh = UiSupport.button("Muat ulang", false);
        refresh.addActionListener(event -> refresh());
        add(UiSupport.pageHeader("Dashboard", "Ringkasan persediaan, status kedaluwarsa, dan rekomendasi tindakan cepat", refresh), BorderLayout.NORTH);

        JPanel cards = new JPanel(new GridLayout(2, 3, 14, 14));
        cards.setOpaque(false);
        String[] headings = {"Produk aktif", "Kategori", "Stok fisik", "Stok layak jual", "Produk mendekati kedaluwarsa", "Potensi kerugian"};
        String[] captions = {"Aktif / total terdaftar", "Kelompok produk", "Total unit di gudang", "Siap dijual (FEFO)", "Sisa umur simpan ≤ 7 hari", "Estimasi nilai stok berisiko"};
        for (int index = 0; index < headings.length; index++) {
            values[index] = new JLabel("—");
            values[index].setFont(values[index].getFont().deriveFont(Font.BOLD, 22f));
            values[index].setForeground(index == 5 ? UiSupport.DANGER : (index == 4 ? UiSupport.WARNING : UiSupport.PRIMARY));

            JPanel inner = new JPanel(new GridLayout(0, 1, 0, 4));
            inner.setOpaque(false);
            inner.add(values[index]);
            inner.add(UiSupport.muted(captions[index]));

            JPanel card = new JPanel(new BorderLayout(0, 8));
            card.setBackground(UiSupport.SURFACE);
            Color accent = index == 5 ? UiSupport.DANGER : (index == 4 ? UiSupport.WARNING : UiSupport.PRIMARY);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(3, 1, 1, 1, new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 120)),
                    BorderFactory.createEmptyBorder(12, 16, 12, 16)));
            JLabel heading = new JLabel("<html>" + headings[index] + "</html>");
            heading.setFont(heading.getFont().deriveFont(Font.BOLD, 13f));
            heading.setForeground(UiSupport.TEXT);
            card.add(heading, BorderLayout.NORTH);
            card.add(inner, BorderLayout.CENTER);
            card.setMinimumSize(new Dimension(0, 108));
            cards.add(card);
        }
        cards.setPreferredSize(new Dimension(720, 236));

        JPanel batchStates = new JPanel(new GridLayout(0, 4, 10, 10));
        batchStates.setOpaque(false);
        for (var state : BatchStatus.values()) {
            JLabel label = new JLabel(state + ": —");
            label.setOpaque(true);
            label.setForeground(UiSupport.statusColor(state));
            label.setBackground(UiSupport.statusBackground(state));
            label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));
            label.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(UiSupport.BORDER),
                    BorderFactory.createEmptyBorder(7, 10, 7, 10)));
            label.setToolTipText(UiSupport.statusDescription(state));
            batchCounts[state.ordinal()] = label;
            batchStates.add(label);
        }
        JPanel statusCard = UiSupport.card("Distribusi status batch", batchStates);

        ScrollContent body = new ScrollContent(null);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        JComponent txSummaryCard = UiSupport.banner(transactions, UiSupport.TEXT, UiSupport.SURFACE, UiSupport.BORDER);
        JComponent[] sections = {
                cards,
                statusCard,
                UiSupport.card("Prioritas penjualan · FEFO", priority),
                UiSupport.card("Produk perlu restock", restock),
                UiSupport.card("Riwayat transaksi terbaru", history),
                txSummaryCard
        };
        for (int index = 0; index < sections.length; index++) {
            sections[index].setAlignmentX(Component.LEFT_ALIGNMENT);
            sections[index].setMaximumSize(new Dimension(Integer.MAX_VALUE, sections[index].getPreferredSize().height));
            body.add(sections[index]);
            body.add(Box.createVerticalStrut(16));
        }

        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        add(scroll, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
    }

    @Override public void refresh() {
        resetDisplay();
        context.run(this, status, context.inventory::loadDashboard, view -> {
            values[0].setText(view.activeProductCount() + " / " + view.productCount());
            values[1].setText(Long.toString(view.categoryCount()));
            values[2].setText(Long.toString(view.physicalStock()));
            values[3].setText(Long.toString(view.sellableStock()));
            values[4].setText(Integer.toString(view.nearExpiryProducts().size()));
            values[5].setText(UiSupport.money(view.potentialLoss()));
            for (JLabel value : values) { value.setToolTipText(value.getText()); }
            for (var state : BatchStatus.values()) {
                batchCounts[state.ordinal()].setText(state + ": " + view.batchStatusCounts().getOrDefault(state, 0L));
            }
            priority.setRows(view.prioritized(), batch -> new Object[]{
                    batch.productName(), batch.batchCode(), batch.expiryDate(), batch.daysRemaining(),
                    batch.status(), batch.quantity(), batch.discountedPrice().<Object>map(amount -> amount).orElse("Tidak dapat dijual")});
            restock.setRows(view.restock(), item -> new Object[]{
                    item.sku(), item.productName(), item.sellableStock(), item.minStock(), item.targetStock(), item.recommendedQuantity()});
            history.setRows(view.transactions().stream().limit(25).toList(), item -> new Object[]{
                    item.createdAt(), item.type(), item.productName(), item.adminUsername(), item.quantity(),
                    item.type() == id.ac.unsil.freshstock.model.TransactionType.SALE ? item.totalSale() : "—"});
            transactions.setText("<html>Ringkasan transaksi: <b>" + view.transactionSummary().transactionCount() + "</b>  •  Total penjualan: <b>"
                    + UiSupport.money(view.transactionSummary().totalSale()) + "</b>  •  Nilai pokok disposal: <b>"
                    + UiSupport.money(view.transactionSummary().disposalCost()) + "</b></html>");
        }, () -> {
            resetDisplay();
            transactions.setText("Gagal memuat ringkasan dashboard. Klik Muat ulang untuk mencoba kembali.");
        });
    }

    private void resetDisplay() {
        priority.setRows(java.util.List.of(), value -> new Object[0]);
        restock.setRows(java.util.List.of(), value -> new Object[0]);
        history.setRows(java.util.List.of(), value -> new Object[0]);
        for (JLabel value : values) { value.setText("—"); }
        for (var state : BatchStatus.values()) { batchCounts[state.ordinal()].setText(state + ": —"); }
        transactions.setText("Memuat ringkasan transaksi…");
    }
}
