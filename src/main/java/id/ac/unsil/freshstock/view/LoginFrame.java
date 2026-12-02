package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.swing.*;

public final class LoginFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final String LOGIN_VIEW = "LOGIN";
    private static final String SETUP_VIEW = "SETUP";

    private final transient UiContext context;
    private final transient Supplier<ControllerResult<Void>> initialize;
    private final transient Runnable loggedIn;
    private final boolean allowInteractiveSetup;

    private final JPanel body = new JPanel(new BorderLayout());
    private final CardLayout formCards = new CardLayout();
    private final JPanel formContainer = new JPanel(formCards);
    private final JLabel subtitle = UiSupport.muted("Persediaan teratur. Makanan lebih terjaga.");

    private final JTextField username = UiSupport.field();
    private final JPasswordField password = new JPasswordField(18);
    private final JButton login = UiSupport.button("Masuk ke FreshStock", true);
    private final JButton retry = UiSupport.button("Coba persiapan lagi", false);

    private final JTextField setupUsername = UiSupport.field();
    private final JPasswordField setupPassword = new JPasswordField(18);
    private final JPasswordField setupConfirm = new JPasswordField(18);
    private final JButton createAdmin = UiSupport.button("Buat Akun Admin & Masuk", true);
    private final JButton switchToLogin = UiSupport.button("Sudah punya akun? Masuk", false);

    private final JLabel status = UiSupport.muted("Menyiapkan koneksi administrator…");
    private final JTextArea statusView = UiSupport.wrappingText("Menyiapkan koneksi administrator…");
    private final JPanel statusBanner;

    public LoginFrame(UiContext context, Runnable loggedIn, Supplier<ControllerResult<Void>> initialize) {
        this(context, loggedIn, initialize, false);
    }

    public LoginFrame(UiContext context, Runnable loggedIn, Supplier<ControllerResult<Void>> initialize, boolean allowInteractiveSetup) {
        super("FreshStock · Masuk");
        this.context = context;
        this.loggedIn = loggedIn;
        this.initialize = initialize;
        this.allowInteractiveSetup = allowInteractiveSetup;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(460, 580);
        setMinimumSize(new Dimension(420, 500));
        setLocationRelativeTo(null);

        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(UiSupport.SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiSupport.BORDER),
                UiSupport.padding(20)));

        JPanel brandRow = new JPanel(new BorderLayout(12, 0));
        brandRow.setOpaque(false);
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel emblem = new JLabel("FS", SwingConstants.CENTER);
        emblem.setOpaque(true);
        emblem.setBackground(UiSupport.PRIMARY);
        emblem.setForeground(Color.WHITE);
        emblem.setFont(emblem.getFont().deriveFont(Font.BOLD, 20f));
        emblem.setPreferredSize(new Dimension(44, 44));
        JPanel emblemWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        emblemWrap.setOpaque(false);
        emblemWrap.add(emblem);
        JPanel brandText = new JPanel(new GridLayout(0, 1, 0, 2));
        brandText.setOpaque(false);
        brandText.add(UiSupport.title("FreshStock"));
        brandText.add(subtitle);
        brandRow.add(emblemWrap, BorderLayout.WEST);
        brandRow.add(brandText, BorderLayout.CENTER);
        brandRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        card.add(brandRow);
        card.add(Box.createVerticalStrut(14));

        formContainer.setOpaque(false);
        formContainer.setAlignmentX(Component.LEFT_ALIGNMENT);
        formContainer.add(buildLoginPanel(), LOGIN_VIEW);
        formContainer.add(buildSetupPanel(), SETUP_VIEW);
        card.add(formContainer);
        card.add(Box.createVerticalStrut(10));

        statusBanner = new JPanel(new BorderLayout());
        statusBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusBanner.setBackground(UiSupport.SURFACE_ALT);
        statusBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiSupport.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        statusView.setRows(2);
        statusBanner.add(statusView, BorderLayout.CENTER);
        card.add(statusBanner);

        status.addPropertyChangeListener("text", event -> syncStatus());
        status.addPropertyChangeListener("foreground", event -> syncStatus());

        ScrollContent wrapper = new ScrollContent(new GridBagLayout());
        wrapper.setBackground(UiSupport.BACKGROUND);
        wrapper.setBorder(UiSupport.padding(14));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 1; gbc.weighty = 1;
        gbc.anchor = GridBagConstraints.NORTH; gbc.fill = GridBagConstraints.HORIZONTAL;
        wrapper.add(card, gbc);

        JScrollPane scroll = new JScrollPane(wrapper);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        body.setBackground(UiSupport.BACKGROUND);
        body.add(scroll, BorderLayout.CENTER);

        setContentPane(body);
        getRootPane().setDefaultButton(login);
        login.setEnabled(false);
        retry.setVisible(false);
        login.addActionListener(event -> login());
        retry.addActionListener(event -> initializeAdministrator());
        createAdmin.addActionListener(event -> createFirstAdmin());
        switchToLogin.addActionListener(event -> showLoginMode());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (context.isBusy()) { context.error(LoginFrame.this, "Tunggu proses yang sedang berjalan selesai."); return; }
                context.auth.logout();
                dispose();
            }
        });
    }

    private JPanel buildLoginPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);

        username.setName("username");
        password.setName("password");
        login.setName("login");
        retry.setName("retry");
        password.setEchoChar('\u2022');
        password.setPreferredSize(new Dimension(220, 34));
        username.setPreferredSize(new Dimension(220, 34));

        panel.add(fieldBlock("Username administrator", username));
        panel.add(Box.createVerticalStrut(10));
        panel.add(fieldBlock("Password", password));
        panel.add(Box.createVerticalStrut(14));

        login.setAlignmentX(Component.LEFT_ALIGNMENT);
        login.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        retry.setAlignmentX(Component.LEFT_ALIGNMENT);
        retry.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        panel.add(login);
        panel.add(Box.createVerticalStrut(8));
        panel.add(retry);
        return panel;
    }

    private JPanel buildSetupPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);

        setupUsername.setName("setupUsername");
        setupUsername.setText("admin");
        setupPassword.setName("setupPassword");
        setupConfirm.setName("setupConfirm");
        createAdmin.setName("createAdmin");
        switchToLogin.setName("switchToLogin");
        setupPassword.setEchoChar('\u2022');
        setupConfirm.setEchoChar('\u2022');
        setupUsername.setPreferredSize(new Dimension(220, 34));
        setupPassword.setPreferredSize(new Dimension(220, 34));
        setupConfirm.setPreferredSize(new Dimension(220, 34));

        panel.add(fieldBlock("Username admin baru", setupUsername));
        panel.add(Box.createVerticalStrut(8));
        panel.add(fieldBlock("Password baru", setupPassword));
        panel.add(Box.createVerticalStrut(8));
        panel.add(fieldBlock("Konfirmasi password", setupConfirm));
        panel.add(Box.createVerticalStrut(12));

        createAdmin.setAlignmentX(Component.LEFT_ALIGNMENT);
        createAdmin.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        switchToLogin.setAlignmentX(Component.LEFT_ALIGNMENT);
        switchToLogin.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        panel.add(createAdmin);
        panel.add(Box.createVerticalStrut(8));
        panel.add(switchToLogin);
        return panel;
    }

    private static JPanel fieldBlock(String label, JComponent input) {
        JPanel block = UiSupport.labeled(label, input);
        block.setAlignmentX(Component.LEFT_ALIGNMENT);
        block.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        return block;
    }

    private void syncStatus() {
        statusView.setText(status.getText());
        statusView.setForeground(status.getForeground());
        statusView.setToolTipText(status.getText());
        boolean isError = UiSupport.DANGER.equals(status.getForeground());
        statusBanner.setBackground(isError ? UiSupport.DANGER_SOFT : UiSupport.SURFACE_ALT);
        statusBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(isError ? UiSupport.DANGER : UiSupport.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        body.revalidate();
    }

    /** Dipanggil entry point setelah frame terlihat, bukan oleh constructor/test. */
    public void initializeAdministrator() {
        login.setEnabled(false);
        retry.setVisible(false);
        AtomicBoolean needsSetup = new AtomicBoolean();
        context.run(body, status, () -> {
            ControllerResult<Void> result = initialize.get();
            if (!result.success() && allowInteractiveSetup && result.code() == ControllerResult.Code.VALIDATION_ERROR) {
                needsSetup.set(true);
                return ControllerResult.success(null);
            }
            return result;
        }, ignored -> {
            if (needsSetup.get()) {
                showSetupMode();
            } else {
                showLoginMode();
            }
        }, () -> {
            showLoginMode();
            login.setEnabled(false);
            retry.setVisible(true);
            body.revalidate();
        });
    }

    private void showLoginMode() {
        setTitle("FreshStock · Masuk");
        subtitle.setText("Persediaan teratur. Makanan lebih terjaga.");
        formCards.show(formContainer, LOGIN_VIEW);
        login.setEnabled(true);
        retry.setVisible(false);
        getRootPane().setDefaultButton(login);
        status.setForeground(UiSupport.MUTED);
        status.setText("Silakan masuk menggunakan akun administrator.");
        username.requestFocusInWindow();
    }

    private void showSetupMode() {
        setTitle("FreshStock · Setup Admin Pertama");
        subtitle.setText("Buat akun admin pertama untuk mulai.");
        formCards.show(formContainer, SETUP_VIEW);
        getRootPane().setDefaultButton(createAdmin);
        status.setForeground(UiSupport.PRIMARY);
        status.setText("Setup satu kali: password akan di-hash aman sebelum disimpan.");
        setupPassword.requestFocusInWindow();
    }

    private void login() {
        String name = username.getText();
        char[] characters = password.getPassword();
        if (name.isBlank() || characters.length == 0) {
            Arrays.fill(characters, '\0');
            context.error(this, "Username dan password wajib diisi.");
            return;
        }
        context.run(body, status, () -> {
            try { return context.auth.login(name, new String(characters)); }
            finally { Arrays.fill(characters, '\0'); }
        }, admin -> {
            password.setText("");
            loggedIn.run();
        }, () -> {
            password.setText("");
            password.requestFocusInWindow();
        });
    }

    private void createFirstAdmin() {
        String name = setupUsername.getText();
        char[] first = setupPassword.getPassword();
        char[] confirm = setupConfirm.getPassword();
        if (name.isBlank() || first.length == 0 || confirm.length == 0) {
            Arrays.fill(first, '\0');
            Arrays.fill(confirm, '\0');
            context.error(this, "Username, password, dan konfirmasi password wajib diisi.");
            return;
        }
        if (!Arrays.equals(first, confirm)) {
            Arrays.fill(first, '\0');
            Arrays.fill(confirm, '\0');
            context.error(this, "Password dan konfirmasi password tidak cocok.");
            setupConfirm.setText("");
            setupConfirm.requestFocusInWindow();
            return;
        }
        Arrays.fill(confirm, '\0');
        context.run(body, status, () -> {
            try { return context.auth.setupFirstAdmin(name, new String(first)); }
            finally { Arrays.fill(first, '\0'); }
        }, admin -> {
            setupPassword.setText("");
            setupConfirm.setText("");
            loggedIn.run();
        }, () -> {
            setupPassword.setText("");
            setupConfirm.setText("");
            setupPassword.requestFocusInWindow();
        });
    }
}
