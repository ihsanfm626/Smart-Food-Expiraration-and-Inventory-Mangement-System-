package id.ac.unsil.freshstock.view;

import com.formdev.flatlaf.FlatLightLaf;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import java.awt.*;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Styling dan konversi input/tampilan bersama; tidak menghitung aturan bisnis. */
public final class UiSupport {
    public static final Color BACKGROUND = Color.decode("#F4F7F5");
    public static final Color SURFACE = Color.WHITE;
    public static final Color SURFACE_ALT = Color.decode("#F8FAF9");
    public static final Color PRIMARY = Color.decode("#216B49");
    public static final Color PRIMARY_SOFT = Color.decode("#E6F2EB");
    public static final Color TEXT = Color.decode("#1C3026");
    public static final Color MUTED = Color.decode("#607268");
    public static final Color BORDER = Color.decode("#DFE7E1");
    public static final Color WARNING = Color.decode("#9A5800");
    public static final Color WARNING_SOFT = Color.decode("#FEF4E6");
    public static final Color DANGER = Color.decode("#B42318");
    public static final Color DANGER_SOFT = Color.decode("#FDECEC");
    public static final Color INFO = Color.decode("#175CD3");
    public static final Color INFO_SOFT = Color.decode("#EAF3FA");
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT);
    public static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm");
    private UiSupport() { }

    public static void installLookAndFeel() {
        if (!FlatLightLaf.setup()) {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (ReflectiveOperationException | UnsupportedLookAndFeelException ignored) { /* Swing default tetap tersedia. */ }
        }
        UIManager.put("defaultFont", new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        UIManager.put("Panel.background", BACKGROUND);
        UIManager.put("Button.arc", 10); UIManager.put("Component.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("Table.rowHeight", 34); UIManager.put("Table.alternateRowColor", SURFACE_ALT);
        UIManager.put("Table.selectionBackground", Color.decode("#D9EDE1"));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Component.focusColor", PRIMARY);
        UIManager.put("ToggleButton.selectedBackground", PRIMARY);
        UIManager.put("ToggleButton.selectedForeground", Color.WHITE);
        UIManager.put("TabbedPane.selectedBackground", SURFACE);
        UIManager.put("TabbedPane.showTabSeparators", true);
    }

    public static String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID"));
        format.setMaximumFractionDigits(0); format.setMinimumFractionDigits(0);
        return format.format(amount);
    }

    public static LocalDate date(String text, String label, boolean optional) {
        if (optional && text.isBlank()) { return null; }
        try { return LocalDate.parse(text.strip(), DATE); }
        catch (java.time.DateTimeException exception) { throw new ValidationException(label + " harus berupa tanggal dd-MM-yyyy yang valid."); }
    }

    public static BigDecimal amount(String text, String label) {
        if (!text.strip().matches("[0-9]+")) { throw new ValidationException(label + " harus berupa angka rupiah utuh tanpa pemisah."); }
        return new BigDecimal(text.strip());
    }

    public static int quantity(JSpinner spinner) {
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            String raw = editor.getTextField().getText().strip();
            if (!raw.matches("[0-9]+")) {
                throw new ValidationException("Jumlah barang harus berupa bilangan bulat tanpa titik, koma, atau huruf.");
            }
            long parsed;
            try {
                parsed = Long.parseLong(raw);
            } catch (NumberFormatException exception) {
                throw new ValidationException("Jumlah barang melebihi batas maksimum bilangan bulat.", exception);
            }
            if (parsed > Integer.MAX_VALUE) {
                throw new ValidationException("Jumlah barang melebihi batas maksimum (" + Integer.MAX_VALUE + ").");
            }
            int value = (int) parsed;
            if (spinner.getModel() instanceof SpinnerNumberModel model) {
                if (model.getMinimum() instanceof Number min && value < min.intValue()) {
                    throw new ValidationException("Jumlah barang minimal " + min.intValue() + ".");
                }
                if (model.getMaximum() instanceof Number max && value > max.intValue()) {
                    throw new ValidationException("Jumlah barang maksimal " + max.intValue() + ".");
                }
            }
            if (!(spinner.getValue() instanceof Number current && current.intValue() == value)) {
                spinner.setValue(value);
            }
            return value;
        }
        try { spinner.commitEdit(); return ((Number) spinner.getValue()).intValue(); }
        catch (java.text.ParseException exception) { throw new ValidationException("Jumlah barang harus berupa bilangan bulat."); }
    }

    public static JSpinner quantitySpinner() { return configureSpinner(new JSpinner(new SpinnerNumberModel(1, 1, Integer.MAX_VALUE, 1))); }
    public static JSpinner stockSpinner(int initial) { return configureSpinner(new JSpinner(new SpinnerNumberModel(initial, 0, Integer.MAX_VALUE, 1))); }

    private static JSpinner configureSpinner(JSpinner spinner) {
        spinner.setEditor(new JSpinner.NumberEditor(spinner, "#"));
        spinner.setPreferredSize(new Dimension(160, 34));
        spinner.setMaximumSize(new Dimension(220, 34));
        return spinner;
    }

    public static JTextField field() { JTextField field = new JTextField(18); field.setPreferredSize(new Dimension(220, 34)); return field; }
    public static JLabel muted(String text) { JLabel label = new JLabel(text); label.setForeground(MUTED); return label; }
    public static JLabel title(String text) { JLabel label = new JLabel(text); label.setFont(label.getFont().deriveFont(Font.BOLD, 22f)); label.setForeground(TEXT); return label; }
    public static Border padding(int size) { return BorderFactory.createEmptyBorder(size, size, size, size); }

    public static JButton button(String text, boolean primary) {
        JButton button = new JButton(text); button.setFocusPainted(false);
        button.setMargin(new Insets(8, 16, 8, 16));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (primary) { button.setBackground(PRIMARY); button.setForeground(Color.WHITE); }
        else { button.setBackground(SURFACE); button.setForeground(TEXT); }
        return button;
    }

    public static JPanel actions(Component... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        panel.setOpaque(false);
        for (Component component : components) { panel.add(component); }
        return panel;
    }

    public static JPanel labeled(String label, JComponent component) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        JLabel text = muted(label); text.setFont(text.getFont().deriveFont(Font.BOLD, 12f));
        panel.add(text, BorderLayout.NORTH); panel.add(component); return panel;
    }

    public static JPanel pageHeader(String name, String subtitle, JButton refresh) {
        JPanel labels = new JPanel(new GridLayout(0, 1, 0, 4));
        labels.setOpaque(false);
        labels.add(title(name)); labels.add(muted(subtitle));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        right.setOpaque(false); right.add(refresh);
        JPanel header = new JPanel(new BorderLayout(16, 8));
        header.setOpaque(false);
        header.add(labels, BorderLayout.CENTER); header.add(right, BorderLayout.EAST);
        return header;
    }

    public static JPanel card(String heading, JComponent content) {
        JPanel card = new JPanel(new BorderLayout(0, 12)); card.setBackground(SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), padding(16)));
        JLabel label = new JLabel(heading); label.setFont(label.getFont().deriveFont(Font.BOLD, 15f)); label.setForeground(TEXT);
        card.add(label, BorderLayout.NORTH); card.add(content); return card;
    }

    public static JPanel banner(JLabel label, Color fg, Color bg, Color border) {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setBackground(bg);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(border), BorderFactory.createEmptyBorder(10, 14, 10, 14)));
        label.setForeground(fg);
        panel.add(label, BorderLayout.CENTER);
        return panel;
    }

    public static JTextArea wrappingText(String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setBorder(null);
        area.setFont(UIManager.getFont("Label.font"));
        area.setForeground(MUTED);
        return area;
    }

    public static String storageDescription(StorageType storage) {
        if (storage == null) { return "—"; }
        return switch (storage) {
            case ROOM -> "ROOM (Suhu ruang)";
            case CHILLER -> "CHILLER (Dingin 2–8°C)";
            case FREEZER -> "FREEZER (Beku ≤0°C)";
        };
    }

    public static String statusDescription(BatchStatus status) {
        if (status == null) { return "—"; }
        return switch (status) {
            case HABIS -> "HABIS (Stok 0)";
            case KEDALUWARSA -> "KEDALUWARSA (≤ 0 hari)";
            case KARANTINA -> "KARANTINA (Simpan tidak cocok)";
            case PRIORITAS -> "PRIORITAS (1–3 hari)";
            case MENDEKATI -> "MENDEKATI (4–7 hari)";
            case PERHATIAN -> "PERHATIAN (8–14 hari)";
            case AMAN -> "AMAN (> 14 hari)";
        };
    }

    public static Color statusColor(BatchStatus status) {
        return switch (status) {
            case KEDALUWARSA, KARANTINA -> DANGER;
            case PRIORITAS, MENDEKATI, PERHATIAN -> WARNING;
            case HABIS -> MUTED;
            case AMAN -> PRIMARY;
        };
    }

    public static Color statusBackground(BatchStatus status) {
        return switch (status) {
            case KEDALUWARSA, KARANTINA -> DANGER_SOFT;
            case PRIORITAS, MENDEKATI, PERHATIAN -> WARNING_SOFT;
            case HABIS -> SURFACE_ALT;
            case AMAN -> PRIMARY_SOFT;
        };
    }

    public static void onTextChange(JTextField field, Runnable action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { action.run(); }
            public void removeUpdate(DocumentEvent event) { action.run(); }
            public void changedUpdate(DocumentEvent event) { action.run(); }
        });
    }

    public record Option<T>(T value, String label) { @Override public String toString() { return label; } }

    public static <T> T selected(JComboBox<Option<T>> combo) {
        int index = combo.getSelectedIndex(); return index < 0 ? null : combo.getItemAt(index).value();
    }

    public static FoodProduct product(JComboBox<Option<FoodProduct>> combo) {
        FoodProduct product = selected(combo);
        if (product == null) { throw new ValidationException("Pilih produk yang tersedia terlebih dahulu."); }
        return product;
    }

    public static void productOptions(JComboBox<Option<FoodProduct>> combo, List<FoodProduct> products, boolean all) {
        FoodProduct old = selected(combo); Long oldId = old == null ? null : old.getId();
        combo.removeAllItems(); if (all) { combo.addItem(new Option<>(null, "Semua produk")); }
        for (FoodProduct product : products) { combo.addItem(new Option<>(product, product.getSku() + " — " + product.getName())); }
        if (oldId != null) {
            for (int index = 0; index < combo.getItemCount(); index++) {
                FoodProduct value = combo.getItemAt(index).value();
                if (value != null && value.getId() == oldId) { combo.setSelectedIndex(index); break; }
            }
        }
    }

    public static <E extends Enum<E>> JComboBox<Option<E>> enumFilter(E[] values, String allLabel) {
        JComboBox<Option<E>> combo = new JComboBox<>(); combo.addItem(new Option<>(null, allLabel));
        for (E value : values) { combo.addItem(new Option<>(value, value.name())); }
        return combo;
    }
}
