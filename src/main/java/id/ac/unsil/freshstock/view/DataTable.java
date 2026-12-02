package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.model.BatchStatus;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;

/** Tabel hanya baca, sorting bertipe, pemilihan model aman, lebar adaptif, dan empty state. */
public final class DataTable<T> extends JPanel {
    private static final long serialVersionUID = 1L;
    private final String[] columns;
    private final int[] preferredWidths;
    private final ReadOnlyModel model = new ReadOnlyModel();
    private final JTable table = new JTable(model);
    private final JScrollPane scroll = new JScrollPane(table);
    private final JLabel count = UiSupport.muted("Belum ada data.");
    private transient List<T> rows = List.of();
    private boolean userResized;
    private boolean customWidths;

    public DataTable(String... columns) {
        super(new BorderLayout(0, 8));
        setOpaque(false);
        this.columns = columns.clone();
        this.preferredWidths = defaultWidths(this.columns);
        table.setRowHeight(34);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setFont(table.getTableHeader().getFont().deriveFont(Font.BOLD, 12.5f));
        table.setFillsViewportHeight(true);
        table.setShowHorizontalLines(true);
        table.setGridColor(UiSupport.BORDER);
        ValueRenderer renderer = new ValueRenderer();
        for (Class<?> type : new Class<?>[]{Object.class, BigDecimal.class, LocalDate.class, LocalDateTime.class, BatchStatus.class, Integer.class, Long.class}) {
            table.setDefaultRenderer(type, renderer);
        }
        scroll.setBorder(BorderFactory.createLineBorder(UiSupport.BORDER));
        scroll.getViewport().setBackground(UiSupport.SURFACE);
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { updateResizeMode(); }
        });
        table.getTableHeader().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseReleased(java.awt.event.MouseEvent event) { captureColumnWidths(); }
        });
        add(scroll, BorderLayout.CENTER);
        add(count, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(640, 220));
        setRows(List.of(), value -> new Object[0]);
    }

    public DataTable<T> widths(int... widths) {
        for (int index = 0; index < Math.min(widths.length, preferredWidths.length); index++) {
            preferredWidths[index] = Math.max(55, widths[index]);
        }
        customWidths = true;
        applyColumnWidths();
        updateResizeMode();
        return this;
    }

    public void setRows(List<T> values, Function<T, Object[]> mapper) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Tabel harus diperbarui pada EDT."); }
        var sorter = table.getRowSorter();
        List<RowSorter.SortKey> sortKeys = sorter == null ? List.of() : new java.util.ArrayList<>(sorter.getSortKeys());
        rows = List.copyOf(values);
        Object[][] cells = rows.stream().map(mapper).toArray(Object[][]::new);
        model.setDataVector(cells, columns);
        if (!customWidths && !userResized && !rows.isEmpty()) {
            fitWidthsToContent(cells);
        }
        applyColumnWidths();
        updateResizeMode();
        if (sorter != null && !sortKeys.isEmpty()) {
            List<RowSorter.SortKey> validKeys = sortKeys.stream()
                    .filter(key -> key.getColumn() >= 0 && key.getColumn() < columns.length).toList();
            if (!validKeys.isEmpty()) {
                sorter.setSortKeys(validKeys);
            }
        }
        count.setText(rows.isEmpty() ? "Belum ada data yang sesuai." : "Menampilkan " + rows.size() + " baris");
    }

    public Optional<T> selected() {
        int index = table.getSelectedRow();
        return index < 0 ? Optional.empty() : Optional.of(rows.get(table.convertRowIndexToModel(index)));
    }
    public JTable table() { return table; }
    public List<T> rows() { return rows; }

    private void captureColumnWidths() {
        if (table.getColumnModel().getColumnCount() != columns.length || table.getAutoResizeMode() != JTable.AUTO_RESIZE_OFF) {
            return;
        }
        for (int index = 0; index < columns.length; index++) {
            int width = table.getColumnModel().getColumn(index).getWidth();
            if (width > 0 && width != preferredWidths[index]) {
                preferredWidths[index] = width;
                userResized = true;
            }
        }
    }

    private void applyColumnWidths() {
        if (table.getColumnModel().getColumnCount() != columns.length) { return; }
        for (int index = 0; index < columns.length; index++) {
            TableColumn column = table.getColumnModel().getColumn(index);
            column.setMinWidth(55);
            column.setPreferredWidth(preferredWidths[index]);
            column.setWidth(preferredWidths[index]);
        }
    }

    private void fitWidthsToContent(Object[][] cells) {
        FontMetrics headerMetrics = table.getTableHeader().getFontMetrics(table.getTableHeader().getFont());
        FontMetrics cellMetrics = table.getFontMetrics(table.getFont());
        for (int col = 0; col < columns.length; col++) {
            int width = headerMetrics.stringWidth(columns[col]) + 28;
            int sample = Math.min(cells.length, 25);
            for (int row = 0; row < sample; row++) {
                if (col < cells[row].length && cells[row][col] != null) {
                    String text = formatDisplay(cells[row][col]);
                    width = Math.max(width, cellMetrics.stringWidth(text) + 26);
                }
            }
            preferredWidths[col] = Math.max(preferredWidths[col], Math.min(260, Math.max(65, width)));
        }
    }

    private void updateResizeMode() {
        int viewportWidth = scroll.getViewport().getWidth();
        if (viewportWidth <= 0) { return; }
        int totalPreferred = 0;
        for (int width : preferredWidths) { totalPreferred += width; }
        int targetMode = totalPreferred <= viewportWidth ? JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS : JTable.AUTO_RESIZE_OFF;
        table.setAutoResizeMode(targetMode);
        if (targetMode == JTable.AUTO_RESIZE_OFF) {
            applyColumnWidths();
        }
    }

    private static int[] defaultWidths(String[] columns) {
        int[] widths = new int[columns.length];
        for (int index = 0; index < columns.length; index++) {
            String header = columns[index];
            widths[index] = switch (header) {
                case "ID" -> 60;
                case "SKU" -> 95;
                case "Jenis", "Tipe", "Aktif", "Aktual", "Syarat" -> 95;
                case "Jumlah", "Minimum", "Target", "Sisa hari", "Diskon (%)" -> 90;
                case "Kedaluwarsa", "Waktu" -> 130;
                case "Produk", "Nama kategori", "Kategori" -> 175;
                default -> Math.max(105, Math.min(180, header.length() * 9 + 32));
            };
        }
        return widths;
    }

    private static String formatDisplay(Object value) {
        if (value instanceof BigDecimal amount) { return UiSupport.money(amount); }
        if (value instanceof LocalDate date) { return UiSupport.DATE.format(date); }
        if (value instanceof LocalDateTime time) { return UiSupport.TIME.format(time); }
        return value == null ? "" : value.toString();
    }

    private static final class ReadOnlyModel extends DefaultTableModel {
        private static final long serialVersionUID = 1L;
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) {
            Class<?> type = null;
            for (int row = 0; row < getRowCount(); row++) {
                Object value = getValueAt(row, column);
                if (value != null) {
                    if (type != null && type != value.getClass()) { return Object.class; }
                    type = value.getClass();
                }
            }
            return type == null ? Object.class : type;
        }
    }

    private static final class ValueRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            String display = value == null ? "" : formatDisplay(value);
            super.getTableCellRendererComponent(table, display, selected, focus, row, column);
            setHorizontalAlignment(value instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT);
            if (!selected) {
                if (value instanceof BatchStatus status) {
                    setForeground(UiSupport.statusColor(status));
                    setBackground(UiSupport.statusBackground(status));
                    setFont(getFont().deriveFont(Font.BOLD));
                } else {
                    setForeground(UiSupport.TEXT);
                    setBackground(row % 2 == 0 ? Color.WHITE : UiSupport.SURFACE_ALT);
                }
            }
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            setToolTipText(display.isEmpty() ? null : display);
            return this;
        }
    }
}
