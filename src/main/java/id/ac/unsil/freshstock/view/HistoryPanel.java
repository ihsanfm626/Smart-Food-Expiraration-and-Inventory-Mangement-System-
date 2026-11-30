package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.controller.InventoryController.HistoryPage;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.HistoryService;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import javax.swing.*;

public final class HistoryPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Riwayat transaksi tidak dapat diedit atau dihapus."), totals = UiSupport.muted("Belum ada ringkasan.");
    private final JComboBox<UiSupport.Option<TransactionType>> type = UiSupport.enumFilter(TransactionType.values(), "Semua transaksi");
    private final JComboBox<UiSupport.Option<FoodProduct>> product = new JComboBox<>();
    private final JTextField from = UiSupport.field(), to = UiSupport.field();
    private final DataTable<HistoryService.TransactionView> table = new DataTable<>("ID", "Waktu", "Tipe", "SKU", "Produk", "Administrator", "Jumlah", "Penjualan", "Nilai pokok");

    public HistoryPanel(UiContext context) {
        super(new BorderLayout(0, 16)); this.context = context; setBorder(UiSupport.padding(24));
        JButton refresh = UiSupport.button("Terapkan filter", true), reset = UiSupport.button("Reset filter", false), detail = UiSupport.button("Lihat detail", false);
        JPanel top = new JPanel(new BorderLayout(0, 16)); top.add(UiSupport.pageHeader("Riwayat Transaksi", "Snapshot jumlah, harga, dan administrator pencatat", refresh), BorderLayout.NORTH);
        JPanel filters = new JPanel(new GridLayout(2, 2, 16, 10)); filters.add(UiSupport.labeled("Jenis transaksi", type)); filters.add(UiSupport.labeled("Produk", product));
        filters.add(UiSupport.labeled("Dari dd-MM-yyyy (opsional)", from)); filters.add(UiSupport.labeled("Sampai dd-MM-yyyy, inklusif (opsional)", to)); top.add(filters);
        top.add(UiSupport.actions(detail, reset), BorderLayout.SOUTH); add(top, BorderLayout.NORTH); add(UiSupport.card("Riwayat tersimpan", table));
        JPanel bottom = new JPanel(new GridLayout(0, 1, 0, 6)); bottom.add(totals); bottom.add(status); add(bottom, BorderLayout.SOUTH);
        refresh.addActionListener(event -> refresh()); reset.addActionListener(event -> { type.setSelectedIndex(0); if (product.getItemCount() > 0) { product.setSelectedIndex(0); } from.setText(""); to.setText(""); refresh(); });
        detail.addActionListener(event -> showSelectedDetail());
        table.table().addMouseListener(new java.awt.event.MouseAdapter() { @Override public void mouseClicked(java.awt.event.MouseEvent event) { if (event.getClickCount() == 2) { showSelectedDetail(); } } });
    }

    private record HistoryData(List<FoodProduct> products, HistoryPage page) { }

    @Override public void refresh() {
        context.form(this, () -> {
            LocalDate start = UiSupport.date(from.getText(), "Tanggal mulai", true), end = UiSupport.date(to.getText(), "Tanggal akhir", true);
            if (start != null && end != null && start.isAfter(end)) { throw new id.ac.unsil.freshstock.exception.ValidationException("Tanggal mulai tidak boleh setelah tanggal akhir."); }
            LocalDateTime fromTime = start == null ? null : start.atStartOfDay(), toTime = end == null ? null : end.plusDays(1).atStartOfDay();
            FoodProduct selected = UiSupport.selected(product); Long id = selected == null ? null : selected.getId(); TransactionType transactionType = UiSupport.selected(type);
            table.setRows(List.of(), value -> new Object[0]);
            context.run(this, status, () -> {
                var products = context.products.loadProducts(); if (!products.success()) { return UiContext.<HistoryData>failure(products); }
                var page = context.inventory.loadHistory(transactionType, id, fromTime, toTime); if (!page.success()) { return UiContext.<HistoryData>failure(page); }
                return ControllerResult.success(new HistoryData(products.data(), page.data()));
            }, data -> {
                UiSupport.productOptions(product, data.products(), true);
                table.setRows(data.page().transactions(), value -> new Object[]{value.id(), value.createdAt(), value.type(), value.sku(), value.productName(), value.adminUsername(), value.quantity(), value.totalSale(), value.totalCost()});
                var summary = data.page().summary(); totals.setText(summary.transactionCount() + " transaksi  •  Penjualan: " + UiSupport.money(summary.totalSale()) + "  •  Biaya disposal: " + UiSupport.money(summary.disposalCost()));
            });
        });
    }

    private void showSelectedDetail() {
        table.selected().ifPresentOrElse(selected -> context.run(this, status, () -> context.inventory.findTransaction(selected.id()), result -> {
            if (result.isEmpty()) { context.error(this, "Transaksi tidak ditemukan. Muat ulang riwayat."); return; }
            var transaction = result.get();
            DataTable<HistoryService.DetailView> details = new DataTable<>("Batch", "Kedaluwarsa", "Penyimpanan", "Jumlah", "Harga pokok", "Harga akhir", "Diskon (%)", "Subtotal");
            details.setRows(transaction.details(), value -> new Object[]{value.batchCode(), value.expiryDate(), value.storage(), value.quantity(), value.unitCost(), value.unitSalePrice(), value.discountPercent(), value.subtotal()});
            JPanel body = new JPanel(new BorderLayout(0, 16)); body.setBorder(UiSupport.padding(24));
            body.add(new JLabel("#" + transaction.id() + " · " + transaction.type() + " · " + transaction.productName() + " · " + transaction.adminUsername() + " · " + UiSupport.TIME.format(transaction.createdAt())), BorderLayout.NORTH);
            body.add(details); body.add(new JLabel("Penjualan: " + UiSupport.money(transaction.totalSale()) + " · Nilai pokok: " + UiSupport.money(transaction.totalCost())), BorderLayout.SOUTH);
            JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Detail transaksi historis", Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setContentPane(body); dialog.setSize(950, 420); dialog.setMinimumSize(new Dimension(650, 350)); dialog.setLocationRelativeTo(this); dialog.setVisible(true);
        }), () -> context.error(this, "Pilih transaksi terlebih dahulu."));
    }
}
