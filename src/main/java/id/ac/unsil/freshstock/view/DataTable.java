package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.model.BatchStatus;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Tabel hanya baca, sorting bertipe, pemilihan model aman, dan empty state. */
public final class DataTable<T> extends JPanel {
    private static final long serialVersionUID = 1L;
    private final String[] columns;
    private final ReadOnlyModel model = new ReadOnlyModel();
    private final JTable table = new JTable(model);
    private final JLabel count = UiSupport.muted("Belum ada data.");
    private transient List<T> rows = List.of();

    public DataTable(String... columns) {
        super(new BorderLayout(0, 8)); this.columns = columns.clone();
        table.setRowHeight(32); table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true); table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getTableHeader().setReorderingAllowed(false); table.setFillsViewportHeight(true);
        ValueRenderer renderer = new ValueRenderer();
        for (Class<?> type : new Class<?>[]{Object.class, BigDecimal.class, LocalDate.class, LocalDateTime.class, BatchStatus.class}) {
            table.setDefaultRenderer(type, renderer);
        }
        add(new JScrollPane(table)); add(count, BorderLayout.SOUTH); setPreferredSize(new Dimension(640, 220));
        setRows(List.of(), value -> new Object[0]);
    }

    public void setRows(List<T> values, Function<T, Object[]> mapper) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Tabel harus diperbarui pada EDT."); }
        rows = List.copyOf(values); Object[][] cells = rows.stream().map(mapper).toArray(Object[][]::new);
        model.setDataVector(cells, columns);
        for (int index = 0; index < columns.length; index++) { table.getColumnModel().getColumn(index).setPreferredWidth(145); }
        count.setText(rows.isEmpty() ? "Belum ada data yang sesuai." : rows.size() + " baris");
    }

    public Optional<T> selected() {
        int index = table.getSelectedRow(); return index < 0 ? Optional.empty() : Optional.of(rows.get(table.convertRowIndexToModel(index)));
    }
    public JTable table() { return table; }
    public List<T> rows() { return rows; }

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
            Object display = value;
            if (value instanceof BigDecimal amount) { display = UiSupport.money(amount); }
            else if (value instanceof LocalDate date) { display = UiSupport.DATE.format(date); }
            else if (value instanceof LocalDateTime time) { display = UiSupport.TIME.format(time); }
            super.getTableCellRendererComponent(table, display, selected, focus, row, column);
            setHorizontalAlignment(value instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT);
            if (!selected) {
                setForeground(value instanceof BatchStatus status ? UiSupport.statusColor(status) : UiSupport.TEXT);
                setBackground(row % 2 == 0 ? Color.WHITE : new Color(248, 250, 249));
            }
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10)); setToolTipText(display == null ? null : display.toString());
            return this;
        }
    }
}
