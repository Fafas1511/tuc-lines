package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.FakePaymentGateway;
import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.app.Bootstrap;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.AuthController;
import gr.tuc.tuclines.sim.SimulationEngine;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;

/**
 * Περιήγηση των ροών κράτησης και ακύρωσης όπως θα τις έκανε ένας χρήστης: συμπλήρωση πεδίων και πάτημα κουμπιών
 * στα πραγματικά παράθυρα (χωρίς να εμφανίζονται), με στιγμιότυπο σε κάθε βήμα. Τα μηνύματα που θα έβγαιναν
 * ως popup καταγράφονται.
 */
public class Walkthrough {
    static Path out;
    static int shotNo;
    static final List<String> messages = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        out = Path.of(a[0]);
        Files.createDirectories(out);
        Path tmp = Files.createTempDirectory("tuclines-walk");
        Path cfg = tmp.resolve("app.properties");
        Files.writeString(cfg, "api.key=\nserver.url=http://127.0.0.1:9\nserver.timeoutSeconds=1\nserver.maxAttempts=1\ndata.dir=" + tmp.resolve("store") + "\n");
        SimulationEngine.getInstance().freezeAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        AppServices s = Bootstrap.start(cfg);
        s.ctx.payments.register("PELAGOS", () -> new FakePaymentGateway("PELAGOS"));
        s.ctx.payments.register("ERMIS", () -> new FakePaymentGateway("ERMIS"));
        Ui.prompter = new Ui.Prompter() {
            public void message(String kind, String text) { messages.add(kind + ": " + text); System.out.println("    [" + kind + "] " + text); }
            public boolean confirm(String text) { System.out.println("    [ΕΡΩΤΗΣΗ → Ναι] " + text); return true; }
        };

        MainFrame f = edt(() -> { MainFrame m = new MainFrame(s); m.addNotify(); m.setSize(1280, 820); return m; });

        step("Επισκέπτης: αναζήτηση χωρίς σύνδεση");
        SearchPanel search = edt(() -> {
            f.showGuest();
            SearchPanel sp = find(f.getRootPane(), SearchPanel.class);
            sp.apply(new SearchPanel.Criteria(s.ctx.db.ports.find("CHQ").get(), s.ctx.db.ports.find("PIR").get(), "09/12/2026", 2, 1));
            return sp;
        });
        shot(f.getRootPane(), "guest-search");

        step("Επισκέπτης πατά «Επιλογή» → παράθυρο σύνδεσης στην ίδια οθόνη (λάθος κωδικός, μετά σωστός)");
        LoginDialog login = edt(() -> { LoginDialog d = new LoginDialog(f, s, "Συνδεθείτε ή δημιουργήστε λογαριασμό για να κλείσετε το δρομολόγιο 21:00"); d.addNotify(); return d; });
        edt(() -> { login.email.setText("mihalis.manolakis@example.gr"); login.pw.setText("λάθος"); button(login.getRootPane(), "Είσοδος").doClick(); return null; });
        shot(login.getRootPane(), "login-dialog-error");
        edt(() -> { login.pw.setText("demo1234"); button(login.getRootPane(), "Είσοδος").doClick(); return null; });
        AuthController.Session sess = login.session();
        System.out.println("    συνδέθηκε: " + (sess == null ? "ΟΧΙ" : sess.displayName()));
        Trip trip = s.bookings.trip("T103-20261209");
        CustomerView cv = edt(() -> {
            SearchPanel.Criteria c = search.criteria();
            f.onLogin(sess);
            CustomerView v = (CustomerView) find(f.getRootPane(), CustomerView.class);
            find(v, SearchPanel.class).apply(c);
            return v;
        });
        shot(f.getRootPane(), "after-login-same-search");

        step("Οδηγός κράτησης: βήμα 1 – «Συνέχεια» με κενά πεδία");
        BookingWizard w = edt(() -> { BookingWizard x = new BookingWizard(f, s, sess.userId(), trip, 2, 1); x.addNotify(); x.setOnShowBookings(() -> cv.tabs().setSelectedIndex(1)); return x; });
        edt(() -> { button(w.getRootPane(), "Συνέχεια").doClick(); return null; });
        shot(w.getRootPane(), "wizard1-errors");

        step("Συμπλήρωση: ΑΔΤ για τον πελάτη, αφαίρεση κενού επιβάτη, «+ Γιώργος Μανωλάκης» (παιδί)");
        edt(() -> {
            List<JTextField> f1 = fields(cards(w, "PassengerCard").get(0));
            f1.get(2).setText("ΑΒ123456");
            button(cards(w, "PassengerCard").get(1), "✕ Αφαίρεση").doClick();
            button(w.getRootPane(), "+ Γιώργος Μανωλάκης").doClick();
            JComboBox<?> acc = combos(cards(w, "PassengerCard").get(0)).get(0);
            for (int i = 0; i < acc.getItemCount(); i++) if (acc.getItemAt(i) == AccommodationType.NUMBERED_SEAT) acc.setSelectedIndex(i);
            JComboBox<?> acc2 = combos(cards(w, "PassengerCard").get(1)).get(0);
            for (int i = 0; i < acc2.getItemCount(); i++) if (acc2.getItemAt(i) == AccommodationType.NUMBERED_SEAT) acc2.setSelectedIndex(i);
            return null;
        });
        shot(w.getRootPane(), "wizard1-filled");
        edt(() -> { button(w.getRootPane(), "Συνέχεια").doClick(); return null; });
        shot(w.getRootPane(), "wizard2-vehicles");

        step("Βήμα 2: κωδικός προσφοράς και «Δέσμευση & Υπολογισμός Κόστους»");
        edt(() -> {
            JTextField promo = fields(w.getRootPane()).stream().filter(t -> t.getColumns() == 14).findFirst().orElseThrow();
            promo.setText("WELCOME15");
            button(w.getRootPane(), "Δέσμευση").doClick();
            return null;
        });
        shot(w.getRootPane(), "wizard3-summary");

        step("Βήμα 4: πληρωμή – πρώτα χωρίς διεύθυνση, μετά με κάρτα που απορρίπτεται, μετά σωστή");
        edt(() -> { button(w.getRootPane(), "Συνέχεια στην Πληρωμή").doClick(); return null; });
        PaymentPanel pp = edt(() -> find(w.getRootPane(), PaymentPanel.class));
        List<JTextField> pf = edt(() -> fields(pp));
        // σειρά: όνομα, διεύθυνση, επωνυμία, ΑΦΜ, ΔΟΥ, αριθμός κάρτας, λήξη, κάτοχος, κινητό IRIS
        edt(() -> { pf.get(5).setText("4000000000009904"); pf.get(6).setText("12/30"); passwords(pp).get(0).setText("123"); button(pp, "Πληρωμή").doClick(); return null; });
        waitFor(() -> messages.size() > 0, 5000);
        edt(() -> { pf.get(1).setText("Ακτή Τομπάζη 5, Χανιά"); button(pp, "Πληρωμή").doClick(); return null; });
        waitFor(() -> messages.size() > 1, 5000);
        shot(w.getRootPane(), "wizard4-payment");
        edt(() -> { pf.get(5).setText("4000000000000002"); button(pp, "Πληρωμή").doClick(); return null; });
        waitFor(() -> edtGet(() -> find(w.getRootPane(), PaymentPanel.class) == null || w.getTitle() != null && button(w.getRootPane(), "Λήψη e-tickets") != null), 8000);
        shot(w.getRootPane(), "wizard5-confirmation");
        String code = s.bookings.myBookings(sess.userId()).get(0).getBookingCode();
        System.out.println("    κράτηση " + code + ": " + s.bookings.booking(code).getStatus());

        step("«Οι κρατήσεις μου» από την επιβεβαίωση");
        edt(() -> { button(w.getRootPane(), "Οι κρατήσεις μου").doClick(); return null; });
        shot(f.getRootPane(), "my-bookings");

        step("Ακύρωση: ολόκληρη (ζωντανή επιστροφή) → μερική (μόνο ο οδηγός ⇒ αυτόματα και το όχημα)");
        CancelDialog cd = edt(() -> { CancelDialog d = new CancelDialog(f, s, sess.userId(), s.bookings.booking(code)); d.addNotify(); return d; });
        shot(cd.getRootPane(), "cancel-whole");
        edt(() -> {
            radio(cd.getRootPane(), "Μόνο ορισμένους").doClick();
            for (JCheckBox b : checks(cd.getRootPane())) b.setSelected(false);
            checks(cd.getRootPane()).stream().filter(b -> b.isEnabled()).forEach(b -> { });
            JCheckBox child = checks(cd.getRootPane()).stream().filter(b -> b.getText().contains("Γιώργος")).findFirst().orElseThrow();
            child.doClick();
            return null;
        });
        shot(cd.getRootPane(), "cancel-child-only");
        edt(() -> {
            JCheckBox me = checks(cd.getRootPane()).stream().filter(b -> b.getText().contains("Μιχ")).findFirst().orElseThrow();
            me.doClick();
            return null;
        });
        shot(cd.getRootPane(), "cancel-driver-selected");
        edt(() -> {
            JCheckBox me = checks(cd.getRootPane()).stream().filter(b -> b.getText().contains("Μιχ")).findFirst().orElseThrow();
            me.doClick();
            button(cd.getRootPane(), "Επιβεβαίωση Ακύρωσης").doClick();
            return null;
        });
        waitFor(() -> edtGet(() -> button(cd.getRootPane(), "Κλείσιμο") != null), 5000);
        shot(cd.getRootPane(), "cancel-done");
        edt(() -> { ((MainFrame.Refreshable) find(f.getRootPane(), MyBookingsPanel.class)).refresh(); return null; });
        shot(f.getRootPane(), "my-bookings-after-cancel");
        System.out.println("\nΜηνύματα που εμφανίστηκαν: " + messages.size());
        System.exit(0);
    }

    // ------------------------------------------------------------------ βοηθήματα
    static void step(String t) { System.out.println("\n▶ " + t); }
    static <T> T edt(Callable<T> c) throws Exception {
        Object[] r = new Object[1];
        Exception[] ex = new Exception[1];
        SwingUtilities.invokeAndWait(() -> { try { r[0] = c.call(); } catch (Exception e) { ex[0] = e; } });
        if (ex[0] != null) throw ex[0];
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }
    static boolean edtGet(Callable<Boolean> c) { try { return edt(c); } catch (Exception e) { return false; } }
    static void waitFor(BooleanSupplier cond, long ms) throws InterruptedException {
        long t0 = System.currentTimeMillis();
        while (!cond.getAsBoolean() && System.currentTimeMillis() - t0 < ms) Thread.sleep(100);
        Thread.sleep(300);
    }
    static void shot(JComponent c, String name) throws Exception {
        String file = String.format("%02d-%s.png", ++shotNo, name);
        edt(() -> { UiSnapshot.shot(c, out.resolve(file)); return null; });
        System.out.println("    📷 " + file);
    }
    static <T> T find(Container c, Class<T> type) { return UiSnapshot.find(c, type); }
    static <T extends Component> List<T> all(Container c, Class<T> type) {
        List<T> r = new ArrayList<>();
        for (Component x : c.getComponents()) {
            if (type.isInstance(x)) r.add(type.cast(x));
            if (x instanceof Container cc) r.addAll(all(cc, type));
        }
        return r;
    }
    static List<JTextField> fields(Container c) { return all(c, JTextField.class).stream().filter(t -> !(t instanceof JPasswordField) && !(t.getParent() instanceof JSpinner.DefaultEditor)).toList(); }
    static List<JPasswordField> passwords(Container c) { return all(c, JPasswordField.class); }
    static List<JComboBox> combos(Container c) { return all(c, JComboBox.class); }
    static List<JCheckBox> checks(Container c) { return all(c, JCheckBox.class); }
    static JButton button(Container c, String prefix) {
        return all(c, JButton.class).stream().filter(b -> b.getText() != null && b.getText().startsWith(prefix) && b.isShowing() | b.isVisible()).findFirst().orElse(null);
    }
    static JRadioButton radio(Container c, String prefix) { return all(c, JRadioButton.class).stream().filter(b -> b.getText().startsWith(prefix)).findFirst().orElseThrow(); }
    static List<Container> cards(Container root, String simpleName) {
        return all(root, Container.class).stream().filter(x -> x.getClass().getSimpleName().equals(simpleName)).map(x -> (Container) x).toList();
    }
}
