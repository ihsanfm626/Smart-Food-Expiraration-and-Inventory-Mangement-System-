package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.function.Supplier;
import javax.swing.*;

public final class LoginFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private final transient UiContext context;
    private final transient Supplier<ControllerResult<Void>> initialize;
    private final transient Runnable loggedIn;
    private final JPanel body = new JPanel(new BorderLayout(0, 24));
    private final JTextField username = UiSupport.field();
    private final JPasswordField password = new JPasswordField(18);
    private final JLabel status = UiSupport.muted("Menyiapkan koneksi administrator…");
    private final JButton login = UiSupport.button("Masuk ke FreshStock", true);
    private final JButton retry = UiSupport.button("Coba persiapan lagi", false);

    public LoginFrame(UiContext context, Runnable loggedIn, Supplier<ControllerResult<Void>> initialize) {
        super("FreshStock · Masuk"); this.context = context; this.loggedIn = loggedIn; this.initialize = initialize;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE); setSize(460, 540); setMinimumSize(new Dimension(420, 500)); setLocationRelativeTo(null);
        body.setBorder(UiSupport.padding(32));
        JPanel branding = new JPanel(); branding.setLayout(new BoxLayout(branding, BoxLayout.Y_AXIS));
        JLabel emblem = new JLabel("FS", SwingConstants.CENTER); emblem.setOpaque(true); emblem.setBackground(UiSupport.PRIMARY); emblem.setForeground(Color.WHITE);
        emblem.setFont(emblem.getFont().deriveFont(Font.BOLD, 24f)); emblem.setBorder(UiSupport.padding(14)); branding.add(emblem); branding.add(Box.createVerticalStrut(18));
        branding.add(UiSupport.title("FreshStock")); branding.add(Box.createVerticalStrut(8)); branding.add(UiSupport.muted("Persediaan teratur. Makanan lebih terjaga."));
        body.add(branding, BorderLayout.NORTH);
        JPanel form = new JPanel(); form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        username.setName("username"); password.setName("password"); login.setName("login"); password.setEchoChar('\u2022');
        form.add(UiSupport.labeled("Username administrator", username)); form.add(Box.createVerticalStrut(16));
        form.add(UiSupport.labeled("Password", password)); form.add(Box.createVerticalStrut(22));
        login.setAlignmentX(Component.LEFT_ALIGNMENT); login.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42)); form.add(login); form.add(Box.createVerticalStrut(12));
        retry.setAlignmentX(Component.LEFT_ALIGNMENT); form.add(retry); body.add(form);
        status.setVerticalAlignment(SwingConstants.TOP); status.setPreferredSize(new Dimension(350, 70)); body.add(status, BorderLayout.SOUTH);
        setContentPane(body); getRootPane().setDefaultButton(login); login.setEnabled(false); retry.setVisible(false);
        login.addActionListener(event -> login()); retry.addActionListener(event -> initializeAdministrator());
        addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent event) {
            if (context.isBusy()) { context.error(LoginFrame.this, "Tunggu proses yang sedang berjalan selesai."); return; }
            context.auth.logout(); dispose();
        } });
    }

    /** Dipanggil entry point setelah frame terlihat, bukan oleh constructor/test. */
    public void initializeAdministrator() {
        login.setEnabled(false); retry.setVisible(false);
        context.run(body, status, initialize, ignored -> { login.setEnabled(true); status.setText("Silakan masuk menggunakan akun administrator."); username.requestFocusInWindow(); },
                () -> { login.setEnabled(false); retry.setVisible(true); status.setToolTipText(status.getText()); });
    }

    private void login() {
        String name = username.getText(); char[] characters = password.getPassword();
        if (name.isBlank() || characters.length == 0) { Arrays.fill(characters, '\0'); context.error(this, "Username dan password wajib diisi."); return; }
        context.run(body, status, () -> {
            try { return context.auth.login(name, new String(characters)); }
            finally { Arrays.fill(characters, '\0'); }
        }, admin -> { password.setText(""); loggedIn.run(); }, () -> { password.setText(""); password.requestFocusInWindow(); });
    }
}

