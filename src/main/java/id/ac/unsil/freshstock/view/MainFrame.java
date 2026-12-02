package id.ac.unsil.freshstock.view;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

public final class MainFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final transient Runnable loggedOut;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JLabel title = new JLabel("Dashboard");
    private final JLabel activity = UiSupport.muted("Siap");
    private final transient Map<String, JPanel> pages = new LinkedHashMap<>();
    private final transient Map<String, JToggleButton> navigation = new LinkedHashMap<>();
    private String activePage;

    public MainFrame(UiContext context, Runnable loggedOut) {
        super("FreshStock · Persediaan Makanan");
        this.context = context;
        this.loggedOut = loggedOut;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1200, 760);
        setMinimumSize(new Dimension(1000, 650));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        JPanel sidebar = new JPanel(new BorderLayout(0, 20));
        sidebar.setPreferredSize(new Dimension(220, 0));
        sidebar.setBackground(UiSupport.SURFACE);
        sidebar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, UiSupport.BORDER),
                UiSupport.padding(20)));

        JPanel brand = new JPanel(new GridLayout(0, 1, 0, 4));
        brand.setOpaque(false);
        JLabel logo = UiSupport.title("FreshStock");
        logo.setForeground(UiSupport.PRIMARY);
        brand.add(logo);
        brand.add(UiSupport.muted("Smart Food Inventory"));
        sidebar.add(brand, BorderLayout.NORTH);

        JPanel menu = new JPanel();
        menu.setLayout(new BoxLayout(menu, BoxLayout.Y_AXIS));
        menu.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        pages.put("Dashboard", new DashboardPanel(context));
        pages.put("Produk", new ProductPanel(context));
        pages.put("Kategori", new CategoryPanel(context));
        pages.put("Stok & Transaksi", new StockPanel(context));
        pages.put("Smart Inventory", new SmartInventoryPanel(context));
        pages.put("Riwayat", new HistoryPanel(context));

        for (var entry : pages.entrySet()) {
            content.add(entry.getValue(), entry.getKey());
            JToggleButton button = new JToggleButton(entry.getKey());
            button.setName("nav:" + entry.getKey());
            button.setHorizontalAlignment(SwingConstants.LEFT);
            button.setMargin(new Insets(10, 14, 10, 14));
            button.setFocusPainted(false);
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.setFont(button.getFont().deriveFont(Font.BOLD, 13f));
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            group.add(button);
            navigation.put(entry.getKey(), button);
            menu.add(button);
            menu.add(Box.createVerticalStrut(6));
            button.addActionListener(event -> {
                if (context.isBusy()) {
                    context.error(this, "Tunggu proses yang sedang berjalan selesai sebelum berpindah halaman.");
                    if (activePage != null) { navigation.get(activePage).setSelected(true); }
                    return;
                }
                showPage(entry.getKey());
            });
        }
        sidebar.add(menu, BorderLayout.CENTER);

        JButton logout = UiSupport.button("Logout", false);
        logout.setName("logout");
        logout.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        JPanel bottomNav = new JPanel(new BorderLayout(0, 12));
        bottomNav.setOpaque(false);
        bottomNav.add(new JSeparator(), BorderLayout.NORTH);
        bottomNav.add(logout, BorderLayout.CENTER);
        sidebar.add(bottomNav, BorderLayout.SOUTH);
        root.add(sidebar, BorderLayout.WEST);

        JPanel workspace = new JPanel(new BorderLayout());
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(UiSupport.SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiSupport.BORDER),
                BorderFactory.createEmptyBorder(14, 24, 14, 24)));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        title.setForeground(UiSupport.TEXT);
        header.add(title, BorderLayout.WEST);

        String administrator = context.auth.currentAdmin().map(value -> value.username()).orElse("Administrator");
        JLabel adminBadge = new JLabel("Admin: " + administrator);
        adminBadge.setForeground(UiSupport.TEXT);
        adminBadge.setFont(adminBadge.getFont().deriveFont(Font.BOLD, 12.5f));
        adminBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiSupport.BORDER),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        adminBadge.setOpaque(true);
        adminBadge.setBackground(UiSupport.SURFACE_ALT);

        activity.setFont(activity.getFont().deriveFont(Font.BOLD, 12f));
        activity.setForeground(UiSupport.PRIMARY);
        JPanel identity = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        identity.setOpaque(false);
        identity.add(activity);
        identity.add(adminBadge);
        header.add(identity, BorderLayout.EAST);

        workspace.add(header, BorderLayout.NORTH);
        workspace.add(content, BorderLayout.CENTER);
        root.add(workspace, BorderLayout.CENTER);
        setContentPane(root);

        context.setBusyChanged(() -> {
            boolean busy = context.isBusy();
            activity.setText(busy ? "Memproses…" : "Siap");
            activity.setForeground(busy ? UiSupport.WARNING : UiSupport.PRIMARY);
        });
        logout.addActionListener(event -> logout());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (context.isBusy()) { context.error(MainFrame.this, "Tunggu proses yang sedang berjalan selesai."); return; }
                if (context.confirm(MainFrame.this, "Tutup FreshStock dan akhiri sesi?")) { context.auth.logout(); dispose(); }
            }
        });
    }

    public void showPage(String name) {
        if (!SwingUtilities.isEventDispatchThread()) { throw new IllegalStateException("Navigasi harus dilakukan pada EDT."); }
        JPanel page = pages.get(name);
        if (page == null) { throw new IllegalArgumentException("Halaman tidak ditemukan."); }
        if (activePage != null && !activePage.equals(name)) { ((Refreshable) pages.get(activePage)).onHide(); }
        activePage = name;
        title.setText(name);
        cards.show(content, name);
        navigation.get(name).setSelected(true);
        for (var entry : navigation.entrySet()) {
            boolean selected = entry.getKey().equals(name);
            entry.getValue().setBackground(selected ? UiSupport.PRIMARY : UiSupport.SURFACE);
            entry.getValue().setForeground(selected ? Color.WHITE : UiSupport.TEXT);
        }
        context.scheduleRefresh(page, ((Refreshable) page)::refresh);
    }

    public List<String> pageNames() { return List.copyOf(pages.keySet()); }

    private void logout() {
        if (context.isBusy()) { context.error(this, "Tunggu proses yang sedang berjalan selesai sebelum logout."); return; }
        if (context.confirm(this, "Akhiri sesi administrator dan kembali ke halaman login?")) {
            if (activePage != null) { ((Refreshable) pages.get(activePage)).onHide(); }
            context.auth.logout();
            loggedOut.run();
        }
    }
}
