package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.*;

import javax.swing.*;
import java.awt.*;

/** UC-08: Διαχείριση Προφίλ (Στοιχεία, Συνταξιδιώτες, Οχήματα, Κάρτες, Τιμολόγηση, Ειδοποιήσεις). */
public class ProfilePanel extends JPanel implements MainFrame.Refreshable {
    private final AppServices s;
    private final String id;
    private final JTabbedPane tabs = new JTabbedPane();

    public ProfilePanel(AppServices s, String customerId) {
        super(new BorderLayout());
        this.s = s; this.id = customerId;
        add(Ui.title("Το προφίλ μου"), BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        refresh();
    }

    @Override public void refresh() {
        int sel = Math.max(0, tabs.getSelectedIndex());
        tabs.removeAll();
        Customer c = s.profile.get(id);
        tabs.addTab("Στοιχεία & Ειδοποιήσεις", personal(c));
        tabs.addTab("Συνταξιδιώτες", companions(c));
        tabs.addTab("Οχήματα", vehicles(c));
        tabs.addTab("Κάρτες / IRIS", payments(c));
        tabs.addTab("Τιμολόγηση", billing(c));
        tabs.addTab("Πορτοφόλι", wallet(c));
        if (sel < tabs.getTabCount()) tabs.setSelectedIndex(sel);
    }

    private JPanel personal(Customer c) {
        JTextField name = new JTextField(c.getFullName(), 24), email = new JTextField(c.getEmail(), 24), mobile = new JTextField(c.getMobilePhone(), 14);
        JComboBox<NotificationChannel> ch = new JComboBox<>(NotificationChannel.values());
        ch.setSelectedItem(c.getPreferredChannel());
        JPanel p = Ui.form("Ονοματεπώνυμο", name, "Email", email, "Κινητό", mobile, "Προτιμώμενο κανάλι ενημέρωσης", ch,
                "Μόνιμος κάτοικος", new JLabel(c.getResidentIsland() == null ? "—" : c.getResidentIsland()),
                "", Ui.button("Αποθήκευση", () -> Ui.act(this, () -> {
                    s.profile.updatePersonal(id, name.getText(), email.getText(), mobile.getText(), (NotificationChannel) ch.getSelectedItem());
                    Ui.info(this, "Τα στοιχεία αποθηκεύτηκαν.");
                })));
        return wrapTop(p);
    }

    private JPanel companions(Customer c) {
        Ui.Model m = new Ui.Model("Ονοματεπώνυμο", "Ημ. Γέννησης", "ΑΔΤ/Διαβ.", "Έκπτωση", "Δικαιολογητικό");
        c.getSavedPassengers().forEach(p -> m.add(p, p.fullName(), Ui.date(p.birthDate()), nz(p.idOrPassportNumber()), p.defaultDiscount().label, nz(p.discountDocNumber())));
        m.done();
        JTable t = Ui.table(m);
        Runnable edit = () -> {
            SavedPassenger old = (SavedPassenger) m.ref(t);
            JTextField name = new JTextField(old == null ? "" : old.fullName(), 20), birth = new JTextField(old == null ? "" : Ui.date(old.birthDate()), 10),
                    doc = new JTextField(old == null ? "" : nz(old.idOrPassportNumber()), 12), dd = new JTextField(old == null ? "" : nz(old.discountDocNumber()), 12);
            JComboBox<DiscountType> d = new JComboBox<>(DiscountType.values());
            if (old != null) d.setSelectedItem(old.defaultDiscount());
            if (JOptionPane.showConfirmDialog(this, Ui.form("Ονοματεπώνυμο", name, "Ημ. Γέννησης", birth, "ΑΔΤ / Διαβατήριο", doc,
                    "Κατηγορία Έκπτωσης", d, "Αριθμός Δικαιολογητικού", dd), old == null ? "+ Προσθήκη συνταξιδιώτη" : "Επεξεργασία", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> {
                    s.profile.saveCompanion(id, old == null ? null : old.savedPassengerId(), name.getText(), Ui.parseDate(birth.getText(), "Ημ. Γέννησης"),
                            doc.getText(), null, (DiscountType) d.getSelectedItem(), dd.getText());
                    refresh();
                });
        };
        return crud(t, edit, () -> { t.clearSelection(); edit.run(); }, () -> {
            SavedPassenger p = (SavedPassenger) m.ref(t);
            if (p != null) Ui.act(this, () -> { s.profile.removeCompanion(id, p.savedPassengerId()); refresh(); });
        });
    }

    private JPanel vehicles(Customer c) {
        Ui.Model m = new Ui.Model("Αριθμός κυκλοφορίας", "Κατηγορία");
        c.getSavedVehicles().forEach(v -> m.add(v, v.licensePlate(), v.category().label));
        m.done();
        JTable t = Ui.table(m);
        Runnable edit = () -> {
            SavedVehicle old = (SavedVehicle) m.ref(t);
            JTextField plate = new JTextField(old == null ? "" : old.licensePlate(), 12);
            JComboBox<VehicleCategory> cat = new JComboBox<>(VehicleCategory.values());
            if (old != null) cat.setSelectedItem(old.category());
            if (JOptionPane.showConfirmDialog(this, Ui.form("Αριθμός κυκλοφορίας", plate, "Κατηγορία", cat), "Όχημα", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> { s.profile.saveVehicle(id, old == null ? null : old.savedVehicleId(), plate.getText(), (VehicleCategory) cat.getSelectedItem()); refresh(); });
        };
        return crud(t, edit, () -> { t.clearSelection(); edit.run(); }, () -> {
            SavedVehicle v = (SavedVehicle) m.ref(t);
            if (v != null) Ui.act(this, () -> { s.profile.removeVehicle(id, v.savedVehicleId()); refresh(); });
        });
    }

    private JPanel payments(Customer c) {
        Ui.Model m = new Ui.Model("Μέθοδος", "Κάτοχος", "Λήξη");
        c.getSavedPaymentMethods().forEach(p -> m.add(p, p.toString(), nz(p.holderName()), nz(p.expiryMonthYear())));
        m.done();
        JTable t = Ui.table(m);
        JPanel p = crud(t, null, () -> {
            JTextField holder = new JTextField(c.getFullName(), 18), pan = new JTextField(19), exp = new JTextField(5);
            JPasswordField cvv = new JPasswordField(4);
            JTextField mobile = new JTextField(c.getMobilePhone(), 14);
            JTabbedPane tp = new JTabbedPane();
            tp.addTab("Κάρτα", Ui.form("Κάτοχος", holder, "Αριθμός κάρτας", pan, "Λήξη (ΜΜ/ΕΕ)", exp, "CVV", cvv,
                    "", new JLabel("<html><small>Η κάρτα γίνεται token στον PelagosPay· αποθηκεύονται μόνο τα 4 τελευταία ψηφία και το token.</small></html>")));
            tp.addTab("IRIS", Ui.form("Κινητό IRIS", mobile));
            if (JOptionPane.showConfirmDialog(this, tp, "Νέο μέσο πληρωμής", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.background(this, () -> {
                    if (tp.getSelectedIndex() == 0) s.profile.saveCard(id, holder.getText(), pan.getText(), exp.getText(), new String(cvv.getPassword()));
                    else s.profile.saveIris(id, mobile.getText());
                    return null;
                }, x -> refresh());
        }, () -> {
            SavedPaymentMethod pm = (SavedPaymentMethod) m.ref(t);
            if (pm != null) Ui.act(this, () -> { s.profile.removePaymentMethod(id, pm.methodId()); refresh(); });
        });
        return p;
    }

    private JPanel billing(Customer c) {
        BillingProfile b = c.getBillingProfile();
        JTextField company = new JTextField(b == null ? "" : b.companyName(), 24), vat = new JTextField(b == null ? "" : b.vatNumber(), 10),
                office = new JTextField(b == null ? "" : b.taxOffice(), 16), addr = new JTextField(b == null ? "" : b.address(), 28);
        return wrapTop(Ui.form("Επωνυμία", company, "ΑΦΜ", vat, "ΔΟΥ", office, "Διεύθυνση", addr, "", Ui.button("Αποθήκευση", () -> Ui.act(this, () -> {
            s.profile.saveBilling(id, new BillingProfile(company.getText(), vat.getText(), office.getText(), addr.getText()));
            Ui.info(this, "Τα στοιχεία τιμολόγησης αποθηκεύτηκαν.");
        }))));
    }

    /** FR-CANC-07: υπόλοιπο και κινήσεις του πορτοφολιού. */
    private JPanel wallet(Customer c) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        JPanel head = new JPanel(new GridLayout(0, 1));
        head.add(Ui.label("Υπόλοιπο: " + Ui.money(c.getWalletBalance()), 22f, Font.BOLD, Ui.ACCENT));
        head.add(Ui.label("Πιστώνεται όταν επιλέγετε επιστροφή ακύρωσης στο πορτοφόλι· χρησιμοποιείται στην πληρωμή κράτησης.", 14f, Font.PLAIN, Ui.MUTED));
        p.add(head, BorderLayout.NORTH);
        Ui.Model m = new Ui.Model("Ημ/νία", "Κίνηση", "Ποσό", "Κράτηση", "Αιτιολογία");
        for (var t : s.payments.walletHistory(id))
            m.add(t, Ui.dt(t.timestamp()), t.type() == TransactionType.WALLET_CREDIT ? "Πίστωση" : "Χρέωση",
                    (t.type() == TransactionType.WALLET_CREDIT ? "+" : "−") + Ui.money(t.amount()), nz(t.bookingCode()), nz(t.reason()));
        m.done();
        p.add(new JScrollPane(Ui.table(m)), BorderLayout.CENTER);
        return p;
    }

    private JPanel crud(JTable t, Runnable edit, Runnable add, Runnable remove) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(new JScrollPane(t), BorderLayout.CENTER);
        JPanel b = edit == null ? Ui.flow(Ui.button("+ Προσθήκη", add), Ui.button("Διαγραφή", remove))
                : Ui.flow(Ui.button("+ Προσθήκη", add), Ui.button("Επεξεργασία", () -> { if (t.getSelectedRow() >= 0) edit.run(); }), Ui.button("Διαγραφή", remove));
        p.add(b, BorderLayout.SOUTH);
        return p;
    }
    private static JPanel wrapTop(JComponent c) { JPanel p = new JPanel(new BorderLayout()); p.add(c, BorderLayout.NORTH); return p; }
    private static String nz(String s) { return s == null ? "" : s; }
}
