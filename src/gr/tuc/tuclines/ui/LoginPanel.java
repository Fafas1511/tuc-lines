package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.NotificationChannel;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** UC-02 (Εγγραφή) και UC-03 (Σύνδεση). */
public class LoginPanel extends JPanel {
    public LoginPanel(AppServices s, MainFrame frame) {
        super(new GridBagLayout());
        JTabbedPane tabs = new JTabbedPane();

        JTextField email = new JTextField(24);
        JPasswordField pw = new JPasswordField(24);
        JButton login = Ui.button("Είσοδος", () -> Ui.act(this, () -> frame.onLogin(s.auth.login(email.getText(), new String(pw.getPassword())))));
        JPanel lp = Ui.form("Email", email, "Κωδικός Πρόσβασης", pw, "", login,
                "", Ui.button("Αναζήτηση δρομολογίων χωρίς σύνδεση", frame::showGuest));
        lp.setBorder(new EmptyBorder(12, 12, 12, 12));
        pw.addActionListener(e -> login.doClick());
        tabs.addTab("Σύνδεση", lp);

        JTextField name = new JTextField(24), rEmail = new JTextField(24), mobile = new JTextField(24);
        JPasswordField rPw = new JPasswordField(24);
        JComboBox<NotificationChannel> ch = new JComboBox<>(NotificationChannel.values());
        JPanel rp = Ui.form("Ονοματεπώνυμο", name, "Email", rEmail, "Κινητό Τηλέφωνο", mobile, "Κωδικός Πρόσβασης (≥ 8)", rPw,
                "Προτιμώμενο Κανάλι Ενημέρωσης", ch,
                "", Ui.button("Δημιουργία Λογαριασμού", () -> Ui.act(this, () -> {
                    var sess = s.auth.register(name.getText(), rEmail.getText(), mobile.getText(), new String(rPw.getPassword()), (NotificationChannel) ch.getSelectedItem());
                    Ui.info(this, "Η εγγραφή ολοκληρώθηκε. Καλώς ήρθατε, " + sess.displayName() + "!");
                    frame.onLogin(sess);
                })));
        rp.setBorder(new EmptyBorder(12, 12, 12, 12));
        tabs.addTab("Εγγραφή", rp);

        JPanel box = new JPanel(new BorderLayout());
        box.add(Ui.title("Καλώς ήρθατε στην TUC Lines"), BorderLayout.NORTH);
        box.add(tabs, BorderLayout.CENTER);
        JLabel hint = new JLabel("<html><small>Λογαριασμοί επίδειξης: βλ. README.md</small></html>");
        hint.setBorder(new EmptyBorder(8, 6, 0, 0));
        box.add(hint, BorderLayout.SOUTH);
        add(box);
    }
}
