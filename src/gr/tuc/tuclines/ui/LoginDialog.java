package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.NotificationChannel;
import gr.tuc.tuclines.model.Role;
import gr.tuc.tuclines.service.AuthController;
import gr.tuc.tuclines.service.BusinessException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Σύνδεση ή εγγραφή χωρίς να φύγει ο επισκέπτης από την αναζήτηση (UC-01 βήμα 6 → UC-03/UC-02): μετά την επιτυχία
 * η κράτηση συνεχίζει κατευθείαν για το δρομολόγιο που είχε επιλέξει.
 */
public class LoginDialog extends JDialog {
    private AuthController.Session session;
    final JTextField email = new JTextField(24);
    final JPasswordField pw = new JPasswordField(24);
    final JTextField rName = new JTextField(24), rEmail = new JTextField(24), rMobile = new JTextField(24);
    final JPasswordField rPw = new JPasswordField(24);
    final JComboBox<NotificationChannel> ch = new JComboBox<>(NotificationChannel.values());
    final JLabel error = Ui.label(" ", 14f, Font.BOLD, Ui.BAD);
    final JTabbedPane tabs = new JTabbedPane();

    public LoginDialog(Window owner, AppServices s, String reason) {
        super(owner, "Σύνδεση για να συνεχίσετε", ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(new EmptyBorder(12, 16, 12, 16));
        root.add(Ui.label(reason, 16f, Font.BOLD, Ui.ACCENT), BorderLayout.NORTH);

        JButton login = Ui.primary("Είσοδος", () -> attempt(() -> s.auth.login(email.getText(), new String(pw.getPassword()))));
        pw.addActionListener(e -> login.doClick());
        JPanel lp = Ui.form("Email", email, "Κωδικός Πρόσβασης", pw, "", login);
        lp.setBorder(new EmptyBorder(10, 6, 10, 6));
        tabs.addTab("Έχω λογαριασμό", lp);
        JPanel rp = Ui.form("Ονοματεπώνυμο", rName, "Email", rEmail, "Κινητό Τηλέφωνο", rMobile, "Κωδικός Πρόσβασης (≥ 8)", rPw,
                "Προτιμώμενο Κανάλι Ενημέρωσης", ch,
                "", Ui.primary("Δημιουργία Λογαριασμού", () -> attempt(() -> s.auth.register(rName.getText(), rEmail.getText(), rMobile.getText(),
                        new String(rPw.getPassword()), (NotificationChannel) ch.getSelectedItem()))));
        rp.setBorder(new EmptyBorder(10, 6, 10, 6));
        tabs.addTab("Νέος πελάτης – Εγγραφή", rp);
        root.add(tabs, BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(error, BorderLayout.CENTER);
        south.add(Ui.button("Άκυρο", this::dispose), BorderLayout.EAST);
        root.add(south, BorderLayout.SOUTH);
        setContentPane(root);
        pack();
        setLocationRelativeTo(owner);
    }

    /** Τα λάθη εμφανίζονται μέσα στο παράθυρο (όχι σε νέο popup), ώστε ο χρήστης να διορθώσει αμέσως. */
    void attempt(java.util.function.Supplier<AuthController.Session> action) {
        try {
            AuthController.Session sess = action.get();
            if (sess.role() != Role.CUSTOMER) { error.setText("Ο λογαριασμός προσωπικού δεν κάνει κρατήσεις – συνδεθείτε από την αρχική οθόνη."); return; }
            session = sess;
            dispose();
        } catch (BusinessException e) {
            error.setText(e.getMessage());
        }
    }
    public AuthController.Session session() { return session; }
}
