package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.Role;
import gr.tuc.tuclines.service.AuthController;
import gr.tuc.tuclines.sim.SimulationEngine;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * [PATTERN: MVC – View/Frame] Κύριο παράθυρο. Οι οθόνες (Views) καλούν τους controllers του πακέτου service και
 * ανανεώνονται ως Observers του EventBus όταν αλλάζουν τα δεδομένα (π.χ. από την προσομοίωση στο παρασκήνιο).
 */
public class MainFrame extends JFrame {
    private final AppServices s;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JLabel clock = new JLabel(), user = new JLabel();
    private final JButton logout = new JButton("Αποσύνδεση");
    private AuthController.Session session;
    private Refreshable current;

    public interface Refreshable { void refresh(); }

    public MainFrame(AppServices s) {
        super("TUC Lines – Σύστημα Ακτοπλοϊκών Κρατήσεων");
        this.s = s;
        Ui.installLookAndFeel();
        SwingUtilities.updateComponentTreeUI(this);
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 820);
        setLocationRelativeTo(null);

        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(new EmptyBorder(6, 12, 6, 12));
        top.setBackground(Ui.ACCENT);
        JLabel brand = new JLabel("⚓ TUC Lines");
        brand.setForeground(Color.WHITE);
        brand.setFont(brand.getFont().deriveFont(Font.BOLD, 22f));
        clock.setForeground(Color.WHITE);
        user.setForeground(Color.WHITE);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(clock); right.add(user); right.add(logout);
        top.add(brand, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);
        logout.addActionListener(e -> {
            if (session == null) {   // επισκέπτης: «Είσοδος» χωρίς να χαθεί η οθόνη
                LoginDialog d = new LoginDialog(this, s, "Σύνδεση στην TUC Lines");
                d.setVisible(true);
                if (d.session() != null) onLogin(d.session());
            } else showLogin();
        });

        getContentPane().add(top, BorderLayout.NORTH);
        getContentPane().add(content, BorderLayout.CENTER);
        showLogin();

        new Timer(1000, e -> updateClock()).start();
        // [Observer] ανανέωση της τρέχουσας οθόνης όταν αλλάζουν δεδομένα (στο EDT)
        s.ctx.events.subscribe(ev -> {
            if (ev.type() == DomainEvent.Type.DATA_CHANGED || ev.type() == DomainEvent.Type.BOOKING_CONFIRMED
                    || ev.type() == DomainEvent.Type.BOOKING_CANCELLED || ev.type() == DomainEvent.Type.TRIP_CANCELLED
                    || ev.type() == DomainEvent.Type.TRIP_DELAYED)
                SwingUtilities.invokeLater(() -> { if (current != null) current.refresh(); });
        });
    }

    private void updateClock() {
        SimulationEngine e = SimulationEngine.getInstance();
        String mode = switch (e.getMode()) {
            case LIVE -> "πραγματικός χρόνος";
            case RUNNING -> "ΠΡΟΣΟΜΟΙΩΣΗ";
            case PAUSED -> "προσομοίωση σε παύση";
            case FINISHED -> "παγωμένη ώρα";
        };
        clock.setText("🕒 " + Ui.dt(e.now()) + "  (" + mode + ")");
    }

    void showLogin() {
        session = null;
        user.setText("");
        logout.setVisible(false);
        show(new LoginPanel(s, this), "login");
    }

    void onLogin(AuthController.Session sess) {
        session = sess;
        user.setText("👤 " + sess.displayName());
        logout.setVisible(true);
        JComponent view = switch (sess.role()) {
            case CUSTOMER -> new CustomerView(s, this, sess.userId());
            case PORT_CLERK -> new ClerkView(s);
            case ADMIN -> new AdminView(s);
        };
        show(view, sess.role().name());
    }

    /** Σύνδεση από την αναζήτηση: εναλλαγή σε προβολή πελάτη με τα ίδια κριτήρια και άνοιγμα του οδηγού κράτησης. */
    void continueBooking(AuthController.Session sess, SearchPanel.Criteria c, gr.tuc.tuclines.model.Trip trip, int passengers, int vehicles) {
        onLogin(sess);
        if (current instanceof CustomerView cv) cv.continueBooking(c, trip, passengers, vehicles);
    }

    /** Αναζήτηση χωρίς σύνδεση (UC-01): ο επισκέπτης βλέπει δρομολόγια· η «Επιλογή» ζητά σύνδεση. */
    void showGuest() {
        user.setText("Επισκέπτης");
        logout.setText("Είσοδος");
        logout.setVisible(true);
        show(new CustomerView(s, this, null), "guest");
    }

    AuthController.Session session() { return session; }
    Role role() { return session == null ? null : session.role(); }

    private void show(JComponent c, String name) {
        content.removeAll();
        content.add(c, name);
        cards.show(content, name);
        current = c instanceof Refreshable r ? r : null;
        if (session != null || !"guest".equals(name)) logout.setText("Αποσύνδεση");
        content.revalidate();
        content.repaint();
        updateClock();
    }
}
