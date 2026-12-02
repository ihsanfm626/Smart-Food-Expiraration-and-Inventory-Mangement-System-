package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.model.Category;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.*;

public final class CategoryPanel extends JPanel implements Refreshable {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final JLabel status = UiSupport.muted("Kategori produk makanan.");
    private final DataTable<Category> table = new DataTable<Category>("ID", "Nama kategori").widths(75, 480);

    public CategoryPanel(UiContext context) {
        super(new BorderLayout(0, 16));
        this.context = context;
        setBorder(UiSupport.padding(24));

        JButton refresh = UiSupport.button("Muat ulang", false);
        JButton add = UiSupport.button("Tambah kategori", true);
        JButton edit = UiSupport.button("Edit", false);
        JButton delete = UiSupport.button("Hapus", false);

        JPanel top = new JPanel(new BorderLayout(0, 16));
        top.setOpaque(false);
        top.add(UiSupport.pageHeader("Kategori", "Kelompokkan produk dengan nama kategori yang jelas (klik ganda baris untuk mengedit)", refresh), BorderLayout.NORTH);
        top.add(UiSupport.actions(add, edit, delete), BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(UiSupport.card("Daftar kategori", table), BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        refresh.addActionListener(event -> refresh());
        add.addActionListener(event -> edit(null));
        edit.addActionListener(event -> table.selected().ifPresentOrElse(this::edit, () -> context.error(this, "Pilih kategori terlebih dahulu.")));
        table.table().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) { table.selected().ifPresent(CategoryPanel.this::edit); }
            }
        });
        delete.addActionListener(event -> table.selected().ifPresentOrElse(value -> {
            if (context.confirm(this, "Hapus kategori “" + value.getName() + "”? Kategori yang dipakai produk tidak dapat dihapus.")) {
                context.run(this, status, () -> context.products.deleteCategory(value.getId()), ignored -> {
                    context.info(this, "Kategori “" + value.getName() + "” berhasil dihapus.");
                    refresh();
                });
            }
        }, () -> context.error(this, "Pilih kategori terlebih dahulu.")));
    }

    @Override public void refresh() {
        table.setRows(List.of(), value -> new Object[0]);
        context.run(this, status, context.products::loadCategories,
                values -> table.setRows(values, value -> new Object[]{value.getId(), value.getName()}),
                () -> table.setRows(List.of(), value -> new Object[0]));
    }

    private void edit(Category existing) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), existing == null ? "Tambah kategori" : "Edit kategori", Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setBorder(UiSupport.padding(24));
        JTextField name = UiSupport.field();
        name.setText(existing == null ? "" : existing.getName());
        FormPanel form = new FormPanel();
        form.field("Nama kategori", name);
        body.add(form, BorderLayout.NORTH);

        JLabel message = UiSupport.muted("Nama wajib diisi, maksimal 100 karakter, dan tidak boleh duplikat.");
        body.add(message, BorderLayout.CENTER);

        JButton save = UiSupport.button("Simpan", true);
        JButton cancel = UiSupport.button("Batal", false);
        body.add(UiSupport.actions(save, cancel), BorderLayout.SOUTH);
        dialog.setContentPane(body);

        save.addActionListener(event -> {
            String text = name.getText();
            context.run(body, message, () -> existing == null ? context.products.createCategory(text) : context.products.updateCategory(existing.getId(), text),
                    value -> {
                        dialog.dispose();
                        refresh();
                    });
        });
        cancel.addActionListener(event -> dialog.dispose());
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) {
                if (!Boolean.TRUE.equals(body.getClientProperty("freshstock.busy"))) { dialog.dispose(); }
            }
        });
        dialog.getRootPane().setDefaultButton(save);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(440, 240));
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
}
