package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.service.SmartInventoryService.BatchView;
import id.ac.unsil.freshstock.service.SmartInventoryService.ProductStock;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.swing.*;

public final class ProductPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Harga dalam rupiah utuh.");
    private final JTextField search = UiSupport.field();
    private final JComboBox<UiSupport.Option<FoodType>> type = UiSupport.enumFilter(FoodType.values(), "Semua jenis");
    private final JComboBox<UiSupport.Option<Category>> category = new JComboBox<>();
    private final JComboBox<String> active = new JComboBox<>(new String[]{"Semua status", "Aktif", "Nonaktif"});
    private final DataTable<FoodProduct> table = new DataTable<FoodProduct>(
            "SKU", "Produk", "Kategori", "Jenis", "Harga jual", "Minimum", "Target", "Syarat simpan", "Stok fisik", "Layak jual", "Aktif")
            .widths(90, 170, 125, 85, 110, 80, 80, 105, 85, 85, 70);
    private transient List<FoodProduct> products = List.of();
    private transient List<Category> categories = List.of();
    private transient Map<Long, ProductStock> stocks = Map.of();
    private boolean loadingFilters;

    public ProductPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        JButton refresh = UiSupport.button("Muat ulang", false);
        JButton find = UiSupport.button("Cari", false);
        JButton resetFilter = UiSupport.button("Reset filter", false);
        JButton add = UiSupport.button("Tambah produk", true);
        JButton edit = UiSupport.button("Edit", false);
        JButton delete = UiSupport.button("Hapus", false);
        JButton deactivate = UiSupport.button("Nonaktifkan", false);
        search.setToolTipText("Cari SKU, nama produk, atau kategori");

        JPanel query = new JPanel(new BorderLayout(8, 0));
        query.setOpaque(false);
        query.add(search, BorderLayout.CENTER);
        query.add(UiSupport.actions(find, resetFilter), BorderLayout.EAST);

        JPanel filters = new JPanel(new GridLayout(1, 3, 12, 0));
        filters.setOpaque(false);
        filters.add(UiSupport.labeled("Kategori", category));
        filters.add(UiSupport.labeled("Jenis", type));
        filters.add(UiSupport.labeled("Status", active));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JComponent header = UiSupport.pageHeader("Produk", "Master produk, kategori, harga, dan batas persediaan (klik ganda baris untuk edit)", refresh);
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        query.setAlignmentX(Component.LEFT_ALIGNMENT);
        filters.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel actionBar = UiSupport.actions(add, edit, delete, deactivate);
        actionBar.setAlignmentX(Component.LEFT_ALIGNMENT);

        top.add(header);
        top.add(Box.createVerticalStrut(14));
        top.add(query);
        top.add(Box.createVerticalStrut(10));
        top.add(filters);
        top.add(Box.createVerticalStrut(14));
        top.add(actionBar);

        add(top, BorderLayout.NORTH);
        add(UiSupport.card("Daftar produk", table), BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        refresh.addActionListener(event -> refresh());
        find.addActionListener(event -> refresh());
        search.addActionListener(event -> refresh());
        resetFilter.addActionListener(event -> {
            loadingFilters = true;
            try {
                search.setText("");
                type.setSelectedIndex(0);
                if (category.getItemCount() > 0) { category.setSelectedIndex(0); }
                active.setSelectedIndex(0);
            } finally {
                loadingFilters = false;
            }
            refresh();
        });
        type.addActionListener(event -> { if (!loadingFilters) { applyFilters(); } });
        category.addActionListener(event -> { if (!loadingFilters) { applyFilters(); } });
        active.addActionListener(event -> { if (!loadingFilters) { applyFilters(); } });
        add.addActionListener(event -> openEditor(null));
        edit.addActionListener(event -> table.selected().ifPresentOrElse(this::openEditor, () -> context.error(this, "Pilih produk terlebih dahulu.")));
        table.table().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) { table.selected().ifPresent(ProductPanel.this::openEditor); }
            }
        });
        delete.addActionListener(event -> selectedAction(false));
        deactivate.addActionListener(event -> selectedAction(true));
    }

    private record Catalog(List<FoodProduct> products, List<Category> categories, List<ProductStock> stocks) { }

    @Override public void refresh() {
        String keyword = search.getText();
        clearCache();
        context.run(this, status, () -> {
            var productResult = context.products.searchProducts(keyword);
            if (!productResult.success()) { return UiContext.<Catalog>failure(productResult); }
            var categoryResult = context.products.loadCategories();
            if (!categoryResult.success()) { return UiContext.<Catalog>failure(categoryResult); }
            var stockResult = context.inventory.loadProductStocks();
            if (!stockResult.success()) { return UiContext.<Catalog>failure(stockResult); }
            return ControllerResult.success(new Catalog(productResult.data(), categoryResult.data(), stockResult.data()));
        }, data -> {
            products = data.products();
            categories = data.categories();
            stocks = data.stocks().stream().collect(Collectors.toMap(ProductStock::productId, Function.identity()));
            loadingFilters = true;
            try {
                Category old = UiSupport.selected(category);
                Long id = old == null ? null : old.getId();
                category.removeAllItems();
                category.addItem(new UiSupport.Option<>(null, "Semua kategori"));
                for (Category value : categories) {
                    category.addItem(new UiSupport.Option<>(value, value.getName()));
                    if (id != null && value.getId() == id) { category.setSelectedIndex(category.getItemCount() - 1); }
                }
            } finally {
                loadingFilters = false;
            }
            applyFilters();
        }, this::clearCache);
    }

    private void clearCache() {
        products = List.of();
        stocks = Map.of();
        table.setRows(List.of(), value -> new Object[0]);
    }

    private void applyFilters() {
        FoodType selectedType = UiSupport.selected(type);
        Category selectedCategory = UiSupport.selected(category);
        int state = active.getSelectedIndex();
        List<FoodProduct> shown = products.stream()
                .filter(value -> selectedType == null || value.getType() == selectedType)
                .filter(value -> selectedCategory == null || value.getCategory().getId() == selectedCategory.getId())
                .filter(value -> state == 0 || (state == 1) == value.isActive())
                .toList();
        table.setRows(shown, value -> {
            ProductStock stock = stocks.get(value.getId());
            return new Object[]{
                    value.getSku(), value.getName(), value.getCategory().getName(), value.getType(), value.getSellingPrice(),
                    value.getMinStock(), value.getTargetStock(), value.getRequiredStorage(),
                    stock == null ? null : stock.physicalStock(),
                    stock == null ? null : stock.sellableStock(),
                    value.isActive() ? "Ya" : "Tidak"
            };
        });
    }

    private void selectedAction(boolean deactivate) {
        table.selected().ifPresentOrElse(product -> {
            String message = deactivate
                    ? "Nonaktifkan “" + product.getName() + "”? Seluruh stok fisik harus nol."
                    : "Hapus “" + product.getName() + "”? Produk yang sudah mempunyai batch atau transaksi tidak dapat dihapus.";
            if (context.confirm(this, message)) {
                context.run(this, status,
                        () -> deactivate ? context.products.deactivateProduct(product.getId()) : context.products.deleteProduct(product.getId()),
                        ignored -> {
                            context.info(this, (deactivate ? "Produk berhasil dinonaktifkan: " : "Produk berhasil dihapus: ") + product.getName());
                            refresh();
                        });
            }
        }, () -> context.error(this, "Pilih produk terlebih dahulu."));
    }

    private void openEditor(FoodProduct existing) {
        if (categories.isEmpty()) {
            context.error(this, "Tambahkan kategori terlebih dahulu, lalu muat ulang produk.");
            return;
        }
        if (existing == null) {
            showEditorDialog(null, false, false);
            return;
        }
        context.run(this, status, () -> context.inventory.loadBatches(existing.getId(), null), batches -> {
            boolean hasBatches = !batches.isEmpty();
            boolean hasStock = batches.stream().mapToInt(BatchView::quantity).sum() > 0;
            showEditorDialog(existing, hasBatches, hasStock);
        });
    }

    private void showEditorDialog(FoodProduct existing, boolean hasBatches, boolean hasStock) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), existing == null ? "Tambah produk" : "Edit produk", Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(UiSupport.padding(24));
        FormPanel form = new FormPanel();
        JTextField sku = UiSupport.field(), name = UiSupport.field(), price = UiSupport.field();
        JComboBox<UiSupport.Option<Category>> categoryInput = new JComboBox<>();
        JComboBox<FoodType> typeInput = new JComboBox<>(FoodType.values());
        JComboBox<StorageType> storage = new JComboBox<>(StorageType.values());
        JSpinner minimum = UiSupport.stockSpinner(existing == null ? 0 : existing.getMinStock());
        JSpinner target = UiSupport.stockSpinner(existing == null ? 1 : existing.getTargetStock());
        JCheckBox enabled = new JCheckBox("Produk aktif", existing == null || existing.isActive());

        for (Category value : categories) {
            categoryInput.addItem(new UiSupport.Option<>(value, value.getName()));
            if (existing != null && value.getId() == existing.getCategory().getId()) {
                categoryInput.setSelectedIndex(categoryInput.getItemCount() - 1);
            }
        }
        if (existing != null) {
            sku.setText(existing.getSku());
            name.setText(existing.getName());
            price.setText(existing.getSellingPrice().toPlainString());
            typeInput.setSelectedItem(existing.getType());
            storage.setSelectedItem(existing.getRequiredStorage());
        }

        if (hasBatches) {
            sku.setEnabled(false);
            typeInput.setEnabled(false);
            storage.setEnabled(false);
            String lockedTip = "Terkunci karena produk sudah memiliki batch.";
            sku.setToolTipText(lockedTip);
            typeInput.setToolTipText(lockedTip);
            storage.setToolTipText(lockedTip);
        }
        if (hasStock) {
            enabled.setEnabled(false);
            enabled.setToolTipText("Tidak dapat dinonaktifkan selama masih ada stok fisik.");
        }

        form.field("SKU", sku);
        form.field("Nama produk", name);
        form.field("Kategori", categoryInput);
        form.field("Jenis makanan", typeInput);
        form.field("Harga jual (rupiah utuh)", price);
        form.field("Stok minimum", minimum);
        form.field("Target stok", target);
        form.field("Syarat penyimpanan", storage);
        form.field("Status", enabled);

        JPanel formBody = new JPanel(new BorderLayout(0, 12));
        formBody.setOpaque(false);
        formBody.add(form, BorderLayout.NORTH);
        String lockNote = hasBatches
                ? (hasStock
                        ? "SKU, jenis, dan syarat simpan dikunci karena sudah ada batch. Status aktif dikunci karena stok fisik masih tersedia."
                        : "SKU, jenis makanan, dan syarat penyimpanan dikunci karena produk sudah memiliki riwayat batch.")
                : "SKU, jenis, dan syarat simpan akan terkunci otomatis setelah batch pertama dicatat.";
        JLabel hintLabel = new JLabel("<html>" + lockNote + "</html>");
        formBody.add(UiSupport.banner(hintLabel,
                hasBatches ? UiSupport.WARNING : UiSupport.MUTED,
                hasBatches ? UiSupport.WARNING_SOFT : UiSupport.SURFACE_ALT,
                UiSupport.BORDER), BorderLayout.SOUTH);

        JScrollPane scroll = new JScrollPane(formBody);
        scroll.setBorder(null);
        body.add(scroll, BorderLayout.CENTER);

        JLabel message = UiSupport.muted("Gunakan angka rupiah tanpa titik/koma (contoh: 20000). Target stok harus melebihi minimum.");
        JButton save = UiSupport.button("Simpan produk", true);
        JButton cancel = UiSupport.button("Batal", false);
        JPanel bottom = new JPanel(new BorderLayout(0, 12));
        bottom.setOpaque(false);
        bottom.add(message, BorderLayout.NORTH);
        bottom.add(UiSupport.actions(save, cancel), BorderLayout.SOUTH);
        body.add(bottom, BorderLayout.SOUTH);

        save.addActionListener(event -> context.form(dialog, () -> {
            Category selected = UiSupport.selected(categoryInput);
            long id = existing == null ? 0 : existing.getId();
            FoodProduct candidate = typeInput.getSelectedItem() == FoodType.FRESH
                    ? new FreshFood(id, sku.getText(), name.getText(), selected, UiSupport.amount(price.getText(), "Harga jual"),
                            UiSupport.quantity(minimum), UiSupport.quantity(target), (StorageType) storage.getSelectedItem(), enabled.isSelected())
                    : new PackagedFood(id, sku.getText(), name.getText(), selected, UiSupport.amount(price.getText(), "Harga jual"),
                            UiSupport.quantity(minimum), UiSupport.quantity(target), (StorageType) storage.getSelectedItem(), enabled.isSelected());
            context.run(body, message, () -> existing == null ? context.products.createProduct(candidate) : context.products.updateProduct(candidate),
                    value -> {
                        dialog.dispose();
                        refresh();
                    });
        }));
        cancel.addActionListener(event -> dialog.dispose());
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) {
                if (!Boolean.TRUE.equals(body.getClientProperty("freshstock.busy"))) { dialog.dispose(); }
            }
        });
        dialog.setContentPane(body);
        dialog.getRootPane().setDefaultButton(save);
        dialog.setSize(660, 640);
        dialog.setMinimumSize(new Dimension(580, 540));
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
}
