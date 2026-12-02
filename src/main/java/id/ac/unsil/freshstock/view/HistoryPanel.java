package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.controller.InventoryController.HistoryPage;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.HistoryService;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import javax.swing.*;

public final class HistoryPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Riwayat transaksi tidak dapat diedit atau dihapus.");
    private final JLabel totals = UiSupport.muted("Belum ada ringkasan.");
    private final JComboBox<UiSupport.Option<TransactionType>> type = UiSupport.enumFilter(TransactionType.values(), "Semua transaksi");
    private final JComboBox<UiSupport.Option<FoodProduct>> product = new JComboBox<>();
    private final JTextField from = UiSupport.field();
    private final JTextField to = UiSupport.field();
    private final DataTable<HistoryService.TransactionView> table = new DataTable<HistoryService.TransactionView>(
            "ID", "Waktu", "Tipe", "SKU", "Produk", "Administrator", "Jumlah", "Penjualan", "Nilai pokok")
            .widths(60, 130, 90, 90, 165, 115, 75, 115, 115);

    public HistoryPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        JButton refresh = UiSupport.button("Terapkan filter", true);
        JButton reset = UiSupport.button("Reset filter", false);
        JButton detail = UiSupport.button("Lihat detail", false);

        from.setToolTipText("Format dd-MM-yyyy, contoh: 01-11-2026");
        to.setToolTipText("Format dd-MM-yyyy (inklusif), contoh: 30-11-2026");

        JPanel top = new JPanel(new BorderLayout(0, 14));
        top.setOpaque(false);
        top.add(UiSupport.pageHeader("Riwayat Transaksi", "Snapshot jumlah, harga, dan administrator pencatat (klik ganda baris untuk melihat detail)", refresh), BorderLayout.NORTH);

        JPanel filters = new JPanel(new GridLayout(2, 2, 16, 10));
        filters.setOpaque(false);
        filters.add(UiSupport.labeled("Jenis transaksi", type));
        filters.add(UiSupport.labeled("Produk", product));
        filters.add(UiSupport.labeled("Dari dd-MM-yyyy (opsional)", from));
        filters.add(UiSupport.labeled("Sampai dd-MM-yyyy, inklusif (opsional)", to));
        top.add(filters, BorderLayout.CENTER);
        top.add(UiSupport.actions(detail, reset), BorderLayout.SOUTH);

        add(top, BorderLayout.NORTH);
        add(UiSupport.card("Riwayat tersimpan", table), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new GridLayout(0, 1, 0, 6));
        bottom.setOpaque(false);
        bottom.add(UiSupport.banner(totals, UiSupport.TEXT, UiSupport.SURFACE, UiSupport.BORDER));
        bottom.add(status);
        add(bottom, BorderLayout.SOUTH);

        refresh.addActionListener(event -> refresh());
        reset.addActionListener(event -> {
            type.setSelectedIndex(0);
            if (product.getItemCount() > 0) { product.setSelectedIndex(0); }
            from.setText("");
            to.setText("");
            refresh();
        });
        detail.addActionListener(event -> showSelectedDetail());
        table.table().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2) { showSelectedDetail(); }
            }
        });
    }

    private record HistoryData(List<FoodProduct> products, HistoryPage page) { }

    @Override public void refresh() {
        context.form(this, () -> {
            LocalDate start = UiSupport.date(from.getText(), "Tanggal mulai", true);
            LocalDate end = UiSupport.date(to.getText(), "Tanggal akhir", true);
            if (start != null && end != null && start.isAfter(end)) {
                throw new id.ac.unsil.freshstock.exception.ValidationException("Tanggal mulai tidak boleh setelah tanggal akhir.");
            }
            LocalDateTime fromTime = start == null ? null : start.atStartOfDay();
            LocalDateTime toTime = end == null ? null : end.plusDays(1).atStartOfDay();
            FoodProduct selected = UiSupport.selected(product);
            Long id = selected == null ? null : selected.getId();
            TransactionType transactionType = UiSupport.selected(type);
            resetDisplay();
            context.run(this, status, () -> {
                var products = context.products.loadProducts();
                if (!products.success()) { return UiContext.<HistoryData>failure(products); }
                var page = context.inventory.loadHistory(transactionType, id, fromTime, toTime);
                if (!page.success()) { return UiContext.<HistoryData>failure(page); }
                return ControllerResult.success(new HistoryData(products.data(), page.data()));
            }, data -> {
                UiSupport.productOptions(product, data.products(), true);
                table.setRows(data.page().transactions(), value -> new Object[]{
                        value.id(), value.createdAt(), value.type(), value.sku(), value.productName(),
                        value.adminUsername(), value.quantity(),
                        value.type() == TransactionType.SALE ? value.totalSale() : "—",
                        value.totalCost()});
                var summary = data.page().summary();
                totals.setText("<html><b>" + summary.transactionCount() + "</b> transaksi  •  Total penjualan: <b>"
                        + UiSupport.money(summary.totalSale()) + "</b>  •  Nilai pokok disposal: <b>"
                        + UiSupport.money(summary.disposalCost()) + "</b></html>");
            }, () -> {
                resetDisplay();
                totals.setText("Gagal memuat ringkasan riwayat. Periksa koneksi lalu klik Terapkan filter.");
            });
        });
    }

    private void resetDisplay() {
        table.setRows(List.of(), value -> new Object[0]);
        totals.setText("Memuat ringkasan riwayat…");
    }

    private void showSelectedDetail() {
        table.selected().ifPresentOrElse(selected -> context.run(this, status, () -> context.inventory.findTransaction(selected.id()), result -> {
            if (result.isEmpty()) { context.error(this, "Transaksi tidak ditemukan. Muat ulang riwayat."); return; }
            var transaction = result.get();
            boolean isSale = transaction.type() == TransactionType.SALE;

            DataTable<HistoryService.DetailView> details = isSale
                    ? new DataTable<HistoryService.DetailView>(
                            "Batch", "Kedaluwarsa", "Penyimpanan", "Jumlah", "Harga pokok", "Harga jual akhir", "Diskon (%)", "Subtotal penjualan")
                            .widths(105, 110, 95, 75, 110, 120, 85, 130)
                    : new DataTable<HistoryService.DetailView>(
                            "Batch", "Kedaluwarsa", "Penyimpanan", "Jumlah", "Harga pokok", "Nilai pokok")
                            .widths(110, 115, 105, 80, 120, 130);

            details.setRows(transaction.details(), value -> isSale
                    ? new Object[]{value.batchCode(), value.expiryDate(), value.storage(), value.quantity(),
                            value.unitCost(), value.unitSalePrice(), value.discountPercent(), value.subtotal()}
                    : new Object[]{value.batchCode(), value.expiryDate(), value.storage(), value.quantity(),
                            value.unitCost(), value.unitCost().multiply(BigDecimal.valueOf(value.quantity()))});

            JPanel metadata = new JPanel(new GridBagLayout());
            metadata.setBackground(UiSupport.SURFACE);
            metadata.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(UiSupport.BORDER),
                    UiSupport.padding(12)));
            addMetaRow(metadata, 0, "Transaksi", "#" + transaction.id() + " · " + transaction.type() + " · " + UiSupport.TIME.format(transaction.createdAt()));
            addMetaRow(metadata, 1, "Produk", transaction.sku() + " — " + transaction.productName());
            addMetaRow(metadata, 2, "Administrator", transaction.adminUsername());

            String footerText = isSale
                    ? "<html>Total penjualan: <b>" + UiSupport.money(transaction.totalSale())
                            + "</b>  •  Nilai pokok batch: <b>" + UiSupport.money(transaction.totalCost()) + "</b></html>"
                    : "<html>Total nilai pokok (" + transaction.type() + "): <b>" + UiSupport.money(transaction.totalCost())
                            + "</b>  •  Penjualan: — (transaksi non-penjualan)</html>";

            JPanel body = new JPanel(new BorderLayout(0, 14));
            body.setBorder(UiSupport.padding(20));
            body.add(metadata, BorderLayout.NORTH);
            body.add(details, BorderLayout.CENTER);
            body.add(UiSupport.banner(new JLabel(footerText), UiSupport.TEXT, UiSupport.SURFACE_ALT, UiSupport.BORDER), BorderLayout.SOUTH);

            JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Detail transaksi historis #" + transaction.id(), Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setContentPane(body);
            dialog.setSize(940, 460);
            dialog.setMinimumSize(new Dimension(650, 350));
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
        }), () -> context.error(this, "Pilih transaksi terlebih dahulu."));
    }

    private static void addMetaRow(JPanel panel, int row, String key, String value) {
        GridBagConstraints left = new GridBagConstraints();
        left.gridx = 0; left.gridy = row; left.anchor = GridBagConstraints.NORTHWEST;
        left.insets = new Insets(2, 0, 4, 14);
        JLabel label = UiSupport.muted(key);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));
        panel.add(label, left);

        GridBagConstraints right = new GridBagConstraints();
        right.gridx = 1; right.gridy = row; right.weightx = 1; right.fill = GridBagConstraints.HORIZONTAL;
        right.insets = new Insets(2, 0, 4, 0);
        JTextArea text = UiSupport.wrappingText(value);
        text.setForeground(UiSupport.TEXT);
        text.setFont(text.getFont().deriveFont(Font.BOLD, 12.5f));
        panel.add(text, right);
    }
}
