package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.BusinessException;
import gr.tuc.tuclines.service.PassengerData;
import gr.tuc.tuclines.service.VehicleData;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Οδηγός κράτησης βήμα-βήμα (UC-04 → UC-05 → UC-10/11 → UC-06):
 * 1 Επιβάτες · 2 Οχήματα & προσφορά · 3 Σύνοψη (δέσμευση 15') · 4 Πληρωμή · 5 Επιβεβαίωση.
 * Η κράτηση δημιουργείται στο πέρασμα 2 → 3 («Δέσμευση & Υπολογισμός Κόστους»). Αν ο έλεγχος αποτύχει, ο οδηγός
 * επιστρέφει στο βήμα όπου βρίσκεται το λάθος.
 */
public class BookingWizard extends JDialog {
    private static final String[] STEPS = {"Επιβάτες", "Οχήματα & προσφορά", "Σύνοψη", "Πληρωμή", "Επιβεβαίωση"};
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy · HH:mm", Locale.forLanguageTag("el"));

    private final AppServices s;
    private final String customerId;
    private final Trip trip;
    private final Customer customer;
    private final StepBar bar = new StepBar(STEPS);
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JButton back = new JButton("← Πίσω"), next = Ui.primary("Συνέχεια →", () -> { });
    private final JLabel footer = Ui.label(" ", 15f, Font.BOLD, Ui.OK);
    private final Ui.Stack passengerList = new Ui.Stack(), vehicleList = new Ui.Stack();
    private final List<PassengerCard> passengers = new ArrayList<>();
    private final List<VehicleCard> vehicles = new ArrayList<>();
    private final JTextField promo = new JTextField(14);
    private final JPanel summaryHolder = new JPanel(new BorderLayout()), paymentHolder = new JPanel(new BorderLayout()),
            doneHolder = new JPanel(new BorderLayout());
    private int step;
    private Booking booking;
    private PaymentPanel payment;
    private Timer countdown;
    private Runnable onShowBookings;
    private final JLabel stepError = Ui.label(" ", 15f, Font.BOLD, Ui.BAD);

    public void setOnShowBookings(Runnable r) { onShowBookings = r; }

    public BookingWizard(Window owner, AppServices s, String customerId, Trip trip, int passengerCount, int vehicleCount) {
        super(owner, "Κράτηση – " + trip.getFromPort() + " → " + trip.getToPort(), ModalityType.APPLICATION_MODAL);
        this.s = s; this.customerId = customerId; this.trip = trip;
        this.customer = s.profile.get(customerId);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.PAGE);
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Color.WHITE);
        top.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.LINE));
        top.add(tripBanner(), BorderLayout.NORTH);
        top.add(bar, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);

        body.setOpaque(false);
        body.add(passengersStep(), "0");
        body.add(vehiclesStep(), "1");
        summaryHolder.setOpaque(false);
        paymentHolder.setOpaque(false);
        doneHolder.setOpaque(false);
        body.add(summaryHolder, "2");
        body.add(paymentHolder, "3");
        body.add(doneHolder, "4");
        root.add(body, BorderLayout.CENTER);

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Ui.LINE), new EmptyBorder(8, 12, 8, 12)));
        foot.add(back, BorderLayout.WEST);
        foot.add(footer, BorderLayout.CENTER);
        footer.setHorizontalAlignment(SwingConstants.CENTER);
        foot.add(next, BorderLayout.EAST);
        root.add(foot, BorderLayout.SOUTH);
        back.addActionListener(e -> back());
        next.addActionListener(e -> next());

        for (int i = 0; i < Math.max(1, passengerCount); i++) addPassenger(i == 0 ? self() : null);
        for (int i = 0; i < vehicleCount; i++)
            addVehicle(i < customer.getSavedVehicles().size() ? customer.getSavedVehicles().get(i) : null);

        setContentPane(root);
        setSize(1180, 760);
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { close(); }
        });
        show(0);
    }

    // ================================================================== Πλοήγηση
    private void show(int i) {
        step = i;
        bar.setCurrent(i);
        cards.show(body, String.valueOf(i));
        back.setVisible(i > 0 && i < 4);
        next.setVisible(i != 3);
        next.setText(switch (i) {
            case 1 -> "Δέσμευση & Υπολογισμός Κόστους →";
            case 2 -> "Συνέχεια στην Πληρωμή →";
            case 4 -> "Κλείσιμο";
            default -> "Συνέχεια →";
        });
        if (i == 1) vehicles.forEach(VehicleCard::refreshDrivers);
        if (i < 2) footer.setText(" ");
    }

    private void next() {
        switch (step) {
            case 0 -> { if (checkPassengers()) show(1); }
            case 1 -> reserve();
            case 2 -> {
                payment = new PaymentPanel(s, customerId, booking, this::confirmed, this::dispose);
                paymentHolder.removeAll();
                paymentHolder.add(payment, BorderLayout.CENTER);
                show(3);
            }
            case 4 -> dispose();
            default -> { }
        }
    }

    private void back() {
        if (step == 3) {
            if (payment != null && payment.isWaiting()) { Ui.info(this, "Εκκρεμεί πληρωμή IRIS· περιμένετε την απόφαση ή επιλέξτε «Συνέχεια αργότερα»."); return; }
            show(2);
        } else if (step == 2) {
            if (!Ui.confirm(this, "Για να αλλάξετε στοιχεία θα αποδεσμευτούν οι θέσεις που κρατήθηκαν. Συνέχεια;")) return;
            release();
            show(1);
        } else if (step > 0) show(step - 1);
    }

    private void close() {
        if (step == 4 || booking == null) { dispose(); return; }
        if (payment != null && payment.isWaiting()) { payment.stop(); dispose(); return; }   // η αναμονή IRIS συνεχίζεται στο παρασκήνιο
        if (Ui.confirm(this, "Να ακυρωθεί η κράτηση που δεν έχει πληρωθεί; Οι θέσεις θα αποδεσμευτούν.")) { release(); dispose(); }
    }

    private void release() {
        if (countdown != null) countdown.stop();
        if (booking != null) Ui.act(this, () -> s.bookings.abandon(customerId, booking.getBookingCode()));
        booking = null;
        footer.setText(" ");
    }

    // ================================================================== Banner
    private JComponent tripBanner() {
        Ship ship = s.ctx.db.read(() -> s.ctx.db.ships.find(trip.getShipCode()).orElse(null));
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 8));
        p.setOpaque(false);
        p.add(Ui.label(portName(trip.getFromPort()) + "  →  " + portName(trip.getToPort()), 20f, Font.BOLD, Ui.ACCENT));
        String when = WHEN.format(trip.effectiveDeparture());
        p.add(Ui.label(Character.toUpperCase(when.charAt(0)) + when.substring(1), 16f, Font.PLAIN, Color.DARK_GRAY));
        p.add(Ui.label("⛴ " + (ship == null ? trip.getShipCode() : ship.getName()), 16f, Font.PLAIN, Color.DARK_GRAY));
        return p;
    }
    private String portName(String code) {
        return s.ctx.db.read(() -> s.ctx.db.ports.find(code).map(Port::getName).orElse(code));
    }

    // ================================================================== Βήμα 1: Επιβάτες
    private JComponent passengersStep() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        JPanel quick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        quick.setOpaque(false);
        quick.setBorder(new EmptyBorder(6, 8, 0, 8));
        quick.add(Ui.label("Ποιοι ταξιδεύουν;", 18f, Font.BOLD, Color.DARK_GRAY));
        quick.add(Box.createHorizontalStrut(12));
        for (SavedPassenger sp : customer.getSavedPassengers())
            quick.add(Ui.button("+ " + sp.fullName(), () -> addPassenger(sp)));
        quick.add(Ui.button("+ Νέος επιβάτης", () -> addPassenger(null)));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(quick, BorderLayout.NORTH);
        stepError.setBorder(new EmptyBorder(0, 14, 0, 8));
        top.add(stepError, BorderLayout.SOUTH);
        p.add(top, BorderLayout.NORTH);
        p.add(Ui.scroll(passengerList), BorderLayout.CENTER);
        return p;
    }

    private SavedPassenger self() {
        return new SavedPassenger(null, customer.getFullName(), customer.getBirthDate(), null, null, DiscountType.NONE, null);
    }

    private void addPassenger(SavedPassenger sp) {
        if (passengers.size() >= 9) { Ui.info(this, "Μέγιστο 9 επιβάτες ανά κράτηση (BR-02)."); return; }
        PassengerCard c = new PassengerCard(sp);
        passengers.add(c);
        rebuild(passengerList, passengers);
    }

    private <T extends JComponent> void rebuild(Ui.Stack stack, List<T> items) {
        stack.removeAll();
        for (T c : items) stack.addCard(c);
        if (items.isEmpty()) {
            JLabel l = Ui.label(stack == vehicleList ? "Δεν έχετε προσθέσει όχημα. Αν ταξιδεύετε χωρίς όχημα, πατήστε «Δέσμευση & Υπολογισμός Κόστους»."
                    : "Προσθέστε τουλάχιστον έναν επιβάτη.", 15f, Font.PLAIN, Ui.MUTED);
            l.setBorder(new EmptyBorder(16, 8, 16, 8));
            stack.addCard(l);
        }
        for (int i = 0; i < passengers.size(); i++) passengers.get(i).setNumber(i + 1);
        if (stack == passengerList && passengers.stream().allMatch(p -> p.err.getText().isBlank())) stepError.setText(" ");
        stack.revalidate();
        stack.repaint();
    }

    /** Έλεγχος στο ίδιο το βήμα: το λάθος σημειώνεται πάνω στο πεδίο (κόκκινο) και στην κάρτα του επιβάτη. */
    private boolean checkPassengers() {
        stepError.setText(" ");
        if (passengers.isEmpty()) { stepError.setText("Προσθέστε τουλάχιστον έναν επιβάτη."); return false; }
        LocalDate dep = trip.getDepartureDateTime().toLocalDate();
        boolean ok = true;
        int adults = 0, disabled = 0, companions = 0, infants = 0;
        for (int i = 0; i < passengers.size(); i++) {
            PassengerCard c = passengers.get(i);
            ok &= c.validateCard(dep);
            Integer age = c.age(dep);
            if (age != null && age >= 18) adults++;
            DiscountType d = (DiscountType) c.disc.getSelectedItem();
            if (d == DiscountType.DISABLED_50) disabled++;
            if (d == DiscountType.DISABLED_COMPANION_50) companions++;
            if (c.infant.isSelected()) infants++;
        }
        if (!ok) { stepError.setText("Διορθώστε τα πεδία που σημειώνονται με κόκκινο."); return false; }
        if (adults == 0) { stepError.setText("Απαιτείται τουλάχιστον ένας ενήλικος επιβάτης."); return false; }
        if (infants > adults) { stepError.setText("Κάθε βρέφος χωρίς θέση χρειάζεται έναν ενήλικο συνοδό."); return false; }
        if (companions > disabled) { stepError.setText("Η έκπτωση «Συνοδός ΑμεΑ» ισχύει για έναν συνοδό ανά επιβάτη ΑμεΑ."); return false; }
        return true;
    }

    private class PassengerCard extends JPanel {
        final JLabel title = Ui.label("", 16f, Font.BOLD, Ui.ACCENT);
        final JTextField name = new JTextField(18), birth = new JTextField(10), id = new JTextField(12), doc = new JTextField(12);
        final JComboBox<AccommodationType> acc = new JComboBox<>();
        final JComboBox<DiscountType> disc = new JComboBox<>(DiscountType.values());
        final JComboBox<String> gender = new JComboBox<>(new String[]{"—", "Άνδρας", "Γυναίκα"});
        final JCheckBox wheel = new JCheckBox("Χρήση αμαξιδίου"), infant = new JCheckBox("Βρέφος χωρίς δική του θέση"),
                save = new JCheckBox("Αποθήκευση στους συνταξιδιώτες μου");
        final JLabel err = Ui.label(" ", 14f, Font.BOLD, Ui.BAD);
        final boolean fromProfile;
        boolean showErrors;

        PassengerCard(SavedPassenger sp) {
            super(new BorderLayout(0, 8));
            setBackground(Ui.CARD);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.LINE, 1, true), new EmptyBorder(10, 14, 12, 14)));
            for (AccommodationType a : AccommodationType.values())
                if (trip.capacity(a) > 0 && s.pricing.hasTariff(trip, a.name())) acc.addItem(a);
            acc.setRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean f) {
                    AccommodationType a = (AccommodationType) v;
                    String text = a == null ? "" : a.label + " – " + Ui.money(s.pricing.tariff(trip, a.name())) + (a.isCabin() ? " ανά καμπίνα" : "")
                            + " (διαθ. " + trip.available(a) + ")";
                    return super.getListCellRendererComponent(l, text, i, sel, f);
                }
            });
            fromProfile = sp != null;
            if (sp != null) {
                name.setText(sp.fullName());
                if (sp.birthDate() != null) birth.setText(Ui.date(sp.birthDate()));
                if (sp.idOrPassportNumber() != null) id.setText(sp.idOrPassportNumber());
                disc.setSelectedItem(sp.defaultDiscount());
                if ("M".equals(sp.gender())) gender.setSelectedIndex(1);
                if ("F".equals(sp.gender())) gender.setSelectedIndex(2);
                if (sp.discountDocNumber() != null) doc.setText(sp.discountDocNumber());
            }
            birth.setToolTipText("ΗΗ/ΜΜ/ΕΕΕΕ");
            disc.addActionListener(e -> updateDoc());
            infant.addActionListener(e -> acc.setEnabled(!infant.isSelected()));
            wheel.setOpaque(false);
            infant.setOpaque(false);
            save.setOpaque(false);
            save.setVisible(!fromProfile);
            updateDoc();
            // Μετά την πρώτη αποτυχημένη «Συνέχεια», ο έλεγχος ξανατρέχει σε κάθε αλλαγή ώστε το κόκκινο να φεύγει αμέσως
            javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
                public void insertUpdate(javax.swing.event.DocumentEvent e) { recheck(); }
                public void removeUpdate(javax.swing.event.DocumentEvent e) { recheck(); }
                public void changedUpdate(javax.swing.event.DocumentEvent e) { recheck(); }
            };
            for (JTextField f : new JTextField[]{name, birth, id, doc}) f.getDocument().addDocumentListener(dl);
            disc.addActionListener(e -> recheck());
            gender.addActionListener(e -> recheck());
            acc.addActionListener(e -> recheck());
            infant.addActionListener(e -> recheck());

            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.add(title, BorderLayout.WEST);
            JButton remove = Ui.button("✕ Αφαίρεση", () -> { passengers.remove(this); rebuild(passengerList, passengers); });
            head.add(remove, BorderLayout.EAST);
            add(head, BorderLayout.NORTH);

            JPanel g = new JPanel(new GridBagLayout());
            g.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(2, 4, 2, 10);
            c.anchor = GridBagConstraints.WEST;
            c.fill = GridBagConstraints.HORIZONTAL;
            Object[][] rows = {
                    {"Ονοματεπώνυμο", name, "Ημ. γέννησης (ΗΗ/ΜΜ/ΕΕΕΕ)", birth, "ΑΔΤ / Διαβατήριο", id},
                    {"Θέση", acc, "Έκπτωση", disc, "Αρ. δικαιολογητικού", doc},
                    {"Φύλο (απαιτείται για κρεβάτι σε κοινή καμπίνα)", gender, " ", new JLabel(), " ", new JLabel()}};
            for (int r = 0; r < rows.length; r++)
                for (int k = 0; k < 3; k++) {
                    c.gridy = r * 2; c.gridx = k; c.weightx = 1;
                    g.add(Ui.label((String) rows[r][k * 2], 13f, Font.PLAIN, Ui.MUTED), c);
                    c.gridy = r * 2 + 1;
                    g.add((Component) rows[r][k * 2 + 1], c);
                }
            // Το φύλο χρειάζεται μόνο όταν διατίθενται κρεβάτια σε κοινές 4κλινες (Ιούλιο–Αύγουστο, αν το ενεργοποίησε η εταιρεία)
            if (!gr.tuc.tuclines.service.PricingService.bedSaleOpen(trip))
                for (Component comp : g.getComponents())
                    if (comp == gender || comp instanceof JLabel l && l.getText().startsWith("Φύλο")) comp.setVisible(false);
            c.gridy = rows.length * 2; c.gridx = 0; c.gridwidth = 3;
            JPanel checks = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
            checks.setOpaque(false);
            checks.add(wheel);
            checks.add(Box.createHorizontalStrut(20));
            checks.add(infant);
            checks.add(Box.createHorizontalStrut(20));
            checks.add(save);
            g.add(checks, c);
            c.gridy = rows.length * 2 + 1;
            g.add(err, c);
            add(g, BorderLayout.CENTER);
        }
        void recheck() {
            if (!showErrors) return;
            if (validateCard(trip.getDepartureDateTime().toLocalDate()) && passengers.stream().allMatch(p -> p.err.getText().isBlank())) stepError.setText(" ");
        }
        Integer age(LocalDate dep) {
            try { return java.time.Period.between(Ui.parseDate(birth.getText(), ""), dep).getYears(); } catch (RuntimeException e) { return null; }
        }
        private void mark(JComponent f, boolean bad) {
            if (f.getClientProperty("origBorder") == null && f.getBorder() != null) f.putClientProperty("origBorder", f.getBorder());
            f.setBorder(bad ? BorderFactory.createLineBorder(Ui.BAD, 2) : (javax.swing.border.Border) f.getClientProperty("origBorder"));
        }
        /** Οι ίδιοι κανόνες με τον BookingBuilder, ελεγμένοι εδώ ώστε το λάθος να φαίνεται αμέσως. */
        boolean validateCard(LocalDate dep) {
            showErrors = true;
            String problem = null;
            for (JComponent f : new JComponent[]{name, birth, id, doc}) mark(f, false);
            Integer age = age(dep);
            DiscountType d = (DiscountType) disc.getSelectedItem();
            if (name.getText().isBlank()) { mark(name, true); problem = "Συμπληρώστε το ονοματεπώνυμο"; }
            else if (birth.getText().isBlank() || age == null) { mark(birth, true); problem = "Ημερομηνία γέννησης στη μορφή ΗΗ/ΜΜ/ΕΕΕΕ"; }
            else if (age < 0) { mark(birth, true); problem = "Η ημερομηνία γέννησης είναι μετά το ταξίδι"; }
            else if (age >= 12 && id.getText().isBlank()) { mark(id, true); problem = "Για επιβάτες από 12 ετών απαιτείται ΑΔΤ ή διαβατήριο"; }
            else if (infant.isSelected() && age > 4) { problem = "«Χωρίς δική του θέση» μόνο για βρέφη 0–4 ετών"; }
            else if (d == DiscountType.INFANT_FREE && age > 4) { problem = "Η έκπτωση βρέφους ισχύει για 0–4 ετών"; }
            else if (d == DiscountType.CHILD_50 && (age < 5 || age > 11)) { problem = "Η έκπτωση παιδιού ισχύει για 5–11 ετών (ηλικία στο ταξίδι: " + age + ")"; }
            else if (acc.getSelectedItem() == AccommodationType.CABIN_4BED_BED && !infant.isSelected() && gender.getSelectedIndex() == 0) {
                problem = "Για κρεβάτι σε κοινή 4κλινη δηλώστε φύλο (οι καμπίνες είναι ίδιου φύλου)";
            }
            else if (d != null && d.needsDocument && doc.getText().isBlank()) { mark(doc, true); problem = "Η έκπτωση «" + d.label + "» θέλει αριθμό δικαιολογητικού"; }
            err.setText(problem == null ? " " : "⚠ " + problem);
            return problem == null;
        }
        void setNumber(int n) { title.setText("Επιβάτης " + n + (n == 1 && name.getText().equals(customer.getFullName()) ? " (εσείς)" : "")); }
        void updateDoc() {
            DiscountType d = (DiscountType) disc.getSelectedItem();
            doc.setEnabled(d != null && d.needsDocument);
            if (!doc.isEnabled()) doc.setText("");
        }
        PassengerData data(int n) {
            LocalDate b = birth.getText().isBlank() ? null : Ui.parseDate(birth.getText(), "Επιβάτης " + n + " – Ημ. γέννησης");
            return new PassengerData(name.getText(), b, id.getText().isBlank() ? null : id.getText().trim(),
                    switch (gender.getSelectedIndex()) { case 1 -> "M"; case 2 -> "F"; default -> null; }, "GR",
                    infant.isSelected() ? null : (AccommodationType) acc.getSelectedItem(), (DiscountType) disc.getSelectedItem(),
                    doc.getText().isBlank() ? null : doc.getText().trim(), wheel.isSelected(), infant.isSelected());
        }
    }

    // ================================================================== Βήμα 2: Οχήματα & προσφορά
    private JComponent vehiclesStep() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        JPanel quick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        quick.setOpaque(false);
        quick.setBorder(new EmptyBorder(6, 8, 0, 8));
        quick.add(Ui.label("Ταξιδεύετε με όχημα;", 18f, Font.BOLD, Color.DARK_GRAY));
        quick.add(Box.createHorizontalStrut(12));
        boolean any = false;
        for (VehicleCategory v : VehicleCategory.values()) any |= v.bookableOnline && trip.capacity(v) > 0 && s.pricing.hasTariff(trip, v.name());
        if (any) {
            for (SavedVehicle sv : customer.getSavedVehicles()) quick.add(Ui.button("+ " + sv.licensePlate(), () -> addVehicle(sv)));
            quick.add(Ui.button("+ Νέο όχημα", () -> addVehicle(null)));
        } else {
            quick.add(Ui.label("Το δρομολόγιο δεν δέχεται συνοδευόμενα οχήματα online.", 15f, Font.PLAIN, Ui.MUTED));
        }
        p.add(quick, BorderLayout.NORTH);
        p.add(Ui.scroll(vehicleList), BorderLayout.CENTER);
        JPanel promoCard = Ui.card(new FlowLayout(FlowLayout.LEFT, 10, 0));
        promoCard.add(Ui.label("Κωδικός προσφοράς (προαιρετικά)", 15f, Font.BOLD, Color.DARK_GRAY));
        promoCard.add(promo);
        promoCard.add(Ui.label("Ισχύει η συμφερότερη έκπτωση· για μόνιμους κατοίκους προστίθεται.", 13f, Font.PLAIN, Ui.MUTED));
        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.setBorder(new EmptyBorder(0, 8, 8, 8));
        south.add(promoCard);
        p.add(south, BorderLayout.SOUTH);
        rebuild(vehicleList, vehicles);
        return p;
    }

    private void addVehicle(SavedVehicle sv) {
        VehicleCard c = new VehicleCard(sv);
        vehicles.add(c);
        c.refreshDrivers();
        rebuild(vehicleList, vehicles);
    }

    private class VehicleCard extends JPanel {
        final JComboBox<VehicleCategory> cat = new JComboBox<>();
        final JTextField plate = new JTextField(12);
        final JComboBox<String> driver = new JComboBox<>();

        VehicleCard(SavedVehicle sv) {
            super(new BorderLayout(14, 0));
            setBackground(Ui.CARD);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.LINE, 1, true), new EmptyBorder(10, 14, 10, 14)));
            for (VehicleCategory v : VehicleCategory.values())
                if (v.bookableOnline && trip.capacity(v) > 0 && s.pricing.hasTariff(trip, v.name())) cat.addItem(v);
            cat.setRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean f) {
                    VehicleCategory c = (VehicleCategory) v;
                    return super.getListCellRendererComponent(l, c == null ? "" : c.label + " – " + Ui.money(s.pricing.tariff(trip, c.name()))
                            + " (διαθ. " + trip.available(c) + ")", i, sel, f);
                }
            });
            if (sv != null) { cat.setSelectedItem(sv.category()); plate.setText(sv.licensePlate()); }
            JPanel g = Ui.form("Κατηγορία", cat, "Αριθμός κυκλοφορίας", plate, "Οδηγός (ενήλικος επιβάτης)", driver);
            add(g, BorderLayout.CENTER);
            JPanel right = new JPanel(new BorderLayout());
            right.setOpaque(false);
            right.add(Ui.button("✕ Αφαίρεση", () -> { vehicles.remove(this); rebuild(vehicleList, vehicles); }), BorderLayout.NORTH);
            add(right, BorderLayout.EAST);
        }
        void refreshDrivers() {
            int sel = Math.max(0, driver.getSelectedIndex());
            driver.removeAllItems();
            for (int i = 0; i < passengers.size(); i++) driver.addItem((i + 1) + ". " + passengers.get(i).name.getText());
            if (sel < driver.getItemCount()) driver.setSelectedIndex(sel);
        }
        VehicleData data() { return new VehicleData((VehicleCategory) cat.getSelectedItem(), plate.getText(), driver.getSelectedIndex()); }
    }

    // ================================================================== Δέσμευση → Βήμα 3: Σύνοψη
    private void reserve() {
        try {
            List<PassengerData> pd = new ArrayList<>();
            for (int i = 0; i < passengers.size(); i++) pd.add(passengers.get(i).data(i + 1));
            booking = s.bookings.reserve(customerId, trip.getTripId(), b -> {
                pd.forEach(b::addPassenger);
                vehicles.forEach(v -> b.addVehicle(v.data()));
                b.promo(promo.getText());
            });
        } catch (RuntimeException e) {
            String m = String.valueOf(e.getMessage());
            if (m.startsWith("Επιβάτης") || m.contains("επιβάτ") || m.contains("ΑμεΑ")) { show(0); stepError.setText(m); }
            else Ui.error(this, e);
            return;
        }
        saveNewCompanions();
        showReserved(booking);
    }

    /** Οι νέοι επιβάτες με «Αποθήκευση» προστίθενται στο προφίλ για αυτόματη συμπλήρωση την επόμενη φορά (FR-AUTH-07). */
    private void saveNewCompanions() {
        for (PassengerCard c : passengers) {
            if (!c.save.isVisible() || !c.save.isSelected()) continue;
            try {
                s.profile.saveCompanion(customerId, null, c.name.getText(), Ui.parseDate(c.birth.getText(), "Ημ. γέννησης"),
                        c.id.getText().isBlank() ? null : c.id.getText().trim(), null, (DiscountType) c.disc.getSelectedItem(),
                        c.doc.getText().isBlank() ? null : c.doc.getText().trim());
                c.save.setVisible(false);
            } catch (RuntimeException ignored) { /* η κράτηση δεν επηρεάζεται */ }
        }
    }

    /** Μετάβαση στη σύνοψη για μια κράτηση που μόλις δεσμεύτηκε. */
    void showReserved(Booking b) {
        booking = b;
        summaryHolder.removeAll();
        summaryHolder.add(summary(b), BorderLayout.CENTER);
        show(2);
        startCountdown();
    }
    /** Μετάβαση στο βήμα πληρωμής (χρησιμοποιείται και από το εργαλείο απόδοσης οθονών). */
    void goToPayment() { if (step == 2) next(); }
    void goTo(int i) { show(i); }

    private void startCountdown() {
        if (countdown != null) countdown.stop();
        countdown = new Timer(1000, e -> {
            if (booking == null || step == 4) { footer.setText(" "); return; }
            Booking cur = s.bookings.booking(booking.getBookingCode());
            if (cur.getPendingPaymentId() != null) { footer.setForeground(Ui.ACCENT); footer.setText("Οι θέσεις σας μένουν δεσμευμένες όσο εκκρεμεί η πληρωμή IRIS"); return; }
            long left = Duration.between(s.ctx.now(), cur.getExpiresAt()).getSeconds();
            if (left <= 0 || cur.getStatus() == BookingStatus.EXPIRED) {
                footer.setForeground(Ui.BAD);
                footer.setText("Η δέσμευση έληξε – οι θέσεις αποδεσμεύτηκαν");
                next.setEnabled(false);
            } else {
                footer.setForeground(left < 120 ? Ui.BAD : Ui.OK);
                footer.setText(String.format("⏱ Οι θέσεις σας είναι δεσμευμένες για %d:%02d", left / 60, left % 60));
            }
        });
        countdown.start();
        next.setEnabled(true);
    }

    private JComponent summary(Booking b) {
        Ui.Stack st = new Ui.Stack();
        JPanel head = Ui.card(new BorderLayout());
        head.add(Ui.label("Σύνοψη κράτησης " + b.getBookingCode(), 18f, Font.BOLD, Ui.ACCENT), BorderLayout.WEST);
        head.add(Ui.label("Ελέγξτε τα στοιχεία πριν την πληρωμή", 14f, Font.PLAIN, Ui.MUTED), BorderLayout.EAST);
        st.addCard(head);

        Ui.Model m = new Ui.Model("Εισιτήριο", "Θέση / όχημα", "Έκπτωση", "Ναύλος", "− Έκπτωση", "Τέλος", "Σύνολο");
        for (Ticket t : b.allTickets()) {
            String what, disc = "";
            if (t instanceof PassengerTicket p) {
                what = (p.isInfantWithoutSeat() ? "Βρέφος χωρίς θέση" : p.getAccommodation().label + (p.getSeatOrCabinNumber() == null ? "" : " " + p.getSeatOrCabinNumber()));
                disc = p.getDiscountType() == DiscountType.NONE ? "" : p.getDiscountType().label;
                what = p.getFullName() + " · " + what;
            } else {
                VehicleTicket v = (VehicleTicket) t;
                what = v.getCategory().label + " " + v.getLicensePlate();
            }
            m.add(t, t.getTicketNumber(), what, disc, Ui.money(t.getBaseFare()), t.getDiscountAmount().signum() == 0 ? "" : "−" + Ui.money(t.getDiscountAmount()),
                    Ui.money(t.serviceFee()), Ui.money(t.total()));
        }
        m.done();
        JTable table = Ui.table(m);
        table.getColumnModel().getColumn(1).setPreferredWidth(320);
        JPanel tableCard = Ui.card(new BorderLayout());
        tableCard.add(table.getTableHeader(), BorderLayout.NORTH);
        tableCard.add(table, BorderLayout.CENTER);
        st.addCard(tableCard);

        BigDecimal discount = b.allTickets().stream().map(Ticket::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fees = b.allTickets().stream().map(Ticket::serviceFee).reduce(BigDecimal.ZERO, BigDecimal::add);
        JPanel total = Ui.card(new BorderLayout());
        JPanel lines = new JPanel(new GridLayout(0, 1));
        lines.setOpaque(false);
        lines.add(Ui.label(b.activePassengers().size() + " επιβάτες" + (b.activeVehicles().isEmpty() ? "" : " · " + b.activeVehicles().size() + " οχήματα"), 15f, Font.PLAIN, Color.DARK_GRAY));
        if (discount.signum() > 0) lines.add(Ui.label("Εκπτώσεις: −" + Ui.money(discount) + (b.getPromoCode() == null ? "" : " (κωδικός " + b.getPromoCode() + ")"), 15f, Font.PLAIN, Ui.OK));
        lines.add(Ui.label("Τέλη υπηρεσίας: " + Ui.money(fees), 15f, Font.PLAIN, Ui.MUTED));
        total.add(lines, BorderLayout.WEST);
        JPanel sum = new JPanel(new GridLayout(0, 1));
        sum.setOpaque(false);
        sum.add(Ui.label("Τελική τιμή (με ΦΠΑ)", 14f, Font.PLAIN, Ui.MUTED));
        sum.add(Ui.label(Ui.money(b.getTotalAmount()), 28f, Font.BOLD, Ui.ACCENT));
        total.add(sum, BorderLayout.EAST);
        st.addCard(total);
        return Ui.scroll(st);
    }

    // ================================================================== Βήμα 5: Επιβεβαίωση
    private void confirmed(Booking b) {
        if (countdown != null) countdown.stop();
        booking = b;
        doneHolder.removeAll();
        doneHolder.add(confirmation(s, b, onShowBookings == null ? null : () -> { dispose(); onShowBookings.run(); }, "Οι κρατήσεις μου"), BorderLayout.CENTER);
        footer.setText(" ");
        show(4);
    }

    /** Οθόνη επιβεβαίωσης (κοινή με το PaymentDialog). */
    static JComponent confirmation(AppServices s, Booking b, Runnable onClose) { return confirmation(s, b, onClose, "Κλείσιμο"); }

    static JComponent confirmation(AppServices s, Booking b, Runnable onClose, String closeLabel) {
        String tickets = s.bookings.eTickets(b.getBookingCode());
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(Ui.PAGE);
        p.setBorder(new EmptyBorder(10, 10, 10, 10));
        JPanel head = Ui.card(new GridLayout(0, 1, 0, 4));
        head.add(Ui.label("✔ Η κράτησή σας επιβεβαιώθηκε", 22f, Font.BOLD, Ui.OK));
        head.add(Ui.label("Κωδικός κράτησης: " + b.getBookingCode(), 20f, Font.BOLD, Ui.ACCENT));
        head.add(Ui.label("Πληρώθηκαν " + Ui.money(b.getTotalAmount()) + ". Τα e-tickets στάλθηκαν και βρίσκονται στο «Οι κρατήσεις μου».", 15f, Font.PLAIN, Color.DARK_GRAY));
        JPanel actions = Ui.flow(Ui.button("Λήψη e-tickets", () -> PaymentDialog.saveTickets(p, b.getBookingCode(), tickets)));
        if (onClose != null) actions.add(Ui.primary(closeLabel, onClose));
        head.add(actions);
        p.add(head, BorderLayout.NORTH);
        JTextArea a = new JTextArea(tickets);
        a.setEditable(false);
        a.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        a.setBorder(new EmptyBorder(8, 8, 8, 8));
        p.add(new JScrollPane(a), BorderLayout.CENTER);
        return p;
    }
}
