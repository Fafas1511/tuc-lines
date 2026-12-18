package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.integration.ErmisGateAdapter;
import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.BusinessException;
import gr.tuc.tuclines.service.PaymentController;

import javax.swing.*;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * UC-06: Πληρωμή (βήμα 4 του οδηγού κράτησης, και αυτόνομα από «Οι κρατήσεις μου» μέσω PaymentDialog). Κάρτα (PelagosPay ή ErmisGate, ρύθμιση διαχειριστή), αποθηκευμένη κάρτα
 * (token PelagosPay) ή IRIS (ErmisGate). Για IRIS εμφανίζεται οθόνη αναμονής με έλεγχο κατάστασης κάθε 3'' –
 * η GUI δεν «παγώνει» και ο πελάτης μπορεί να κλείσει το παράθυρο (ο έλεγχος συνεχίζεται στο παρασκήνιο).
 */
public class PaymentPanel extends JPanel {
    private final AppServices s;
    private final String customerId;
    private final Booking booking;
    private final java.util.function.Consumer<Booking> onConfirmed;
    private final Runnable onLater;
    private Timer poll;
    private volatile boolean checking;

    /**
     * @param onConfirmed καλείται όταν η πληρωμή εγκριθεί (κάρτα αμέσως, IRIS μετά τον έλεγχο κατάστασης)
     * @param onLater     καλείται όταν ο πελάτης επιλέξει να συνεχίσει αργότερα την αναμονή IRIS
     */
    public PaymentPanel(AppServices s, String customerId, Booking booking, java.util.function.Consumer<Booking> onConfirmed, Runnable onLater) {
        super(new BorderLayout());
        this.s = s; this.customerId = customerId; this.booking = booking; this.onConfirmed = onConfirmed; this.onLater = onLater;
        setBackground(Ui.PAGE);
        if (booking.getPendingPaymentId() != null) showWaiting("Εκκρεμεί πληρωμή IRIS – εγκρίνετέ την στην εφαρμογή της τράπεζάς σας.");
        else showForm();
    }
    public boolean isWaiting() { return poll != null && poll.isRunning(); }
    public void stop() { if (poll != null) poll.stop(); }
    private void setContent(JComponent c) {
        removeAll();
        add(c, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void showForm() {
        Customer c = s.profile.get(customerId);
        JRadioButton receipt = new JRadioButton("Απόδειξη", !"INVOICE".equals(booking.getInvoiceOrReceipt())), invoice = new JRadioButton("Τιμολόγιο", "INVOICE".equals(booking.getInvoiceOrReceipt()));
        ButtonGroup g1 = new ButtonGroup(); g1.add(receipt); g1.add(invoice);
        JTextField bName = new JTextField(c.getFullName(), 22), bAddr = new JTextField(22), company = new JTextField(22), vat = new JTextField(10), taxOffice = new JTextField(14);
        BillingProfile bp = c.getBillingProfile();
        if (bp != null) { company.setText(bp.companyName()); vat.setText(bp.vatNumber()); taxOffice.setText(bp.taxOffice()); bAddr.setText(bp.address()); }

        JComboBox<Object> method = new JComboBox<>();
        method.addItem("Νέα κάρτα");
        method.addItem("IRIS (κινητό)");
        java.math.BigDecimal wallet = c.getWalletBalance();
        String walletItem = "Πορτοφόλι TUC Lines (υπόλοιπο " + Ui.money(wallet) + ")";
        if (wallet.compareTo(booking.getTotalAmount()) >= 0) method.addItem(walletItem);
        c.getSavedPaymentMethods().forEach(method::addItem);
        JTextField pan = new JTextField(19), exp = new JTextField(7), holder = new JTextField(c.getFullName(), 18), mobile = new JTextField(c.getMobilePhone(), 14);
        JPasswordField cvv = new JPasswordField(4);
        JCheckBox save = new JCheckBox("Αποθήκευση κάρτας στο προφίλ (ως token)");
        JPanel cardPanel = Ui.form("Αριθμός κάρτας", pan, "Λήξη (ΜΜ/ΕΕ)", exp, "CVC", cvv, "Κάτοχος", holder, "", save);
        JPanel irisPanel = Ui.form("Κινητό IRIS", mobile, "", new JLabel("<html><small>Μετά την «Πληρωμή» εγκρίνετε τη συναλλαγή στην εφαρμογή της τράπεζάς σας.</small></html>"));
        JPanel savedPanel = new JPanel();
        savedPanel.setOpaque(false);
        CardLayout cl = new CardLayout();
        JPanel methodCards = new JPanel(cl);
        methodCards.setOpaque(false);
        methodCards.add(cardPanel, "card"); methodCards.add(irisPanel, "iris"); methodCards.add(savedPanel, "saved");
        method.addActionListener(e -> {
            Object m = method.getSelectedItem();
            if (m instanceof SavedPaymentMethod sp) {
                if ("IRIS".equals(sp.method())) { mobile.setText(sp.irisMobile()); cl.show(methodCards, "iris"); }
                else { savedPanel.removeAll(); savedPanel.add(new JLabel(sp.toString())); cl.show(methodCards, "saved"); }
            } else if (walletItem.equals(m)) {
                savedPanel.removeAll();
                savedPanel.add(Ui.label("Θα χρεωθούν " + Ui.money(booking.getTotalAmount()) + " από το πορτοφόλι σας.", 15f, Font.PLAIN, Color.DARK_GRAY));
                cl.show(methodCards, "saved");
            } else cl.show(methodCards, method.getSelectedIndex() == 1 ? "iris" : "card");
        });

        JLabel progress = Ui.label(" ", 15f, Font.BOLD, Ui.MUTED);
        JButton pay = Ui.primary("Πληρωμή " + Ui.money(booking.getTotalAmount()), () -> { });
        pay.addActionListener(e -> {
            Object m = method.getSelectedItem();
            PaymentDetails d;
            if (m instanceof SavedPaymentMethod sp && "CARD".equals(sp.method())) d = PaymentDetails.savedCard(sp.paymentGatewayToken(), sp.holderName());
            else if (walletItem.equals(m)) d = PaymentDetails.wallet();
            else if (method.getSelectedIndex() == 1 || m instanceof SavedPaymentMethod) d = PaymentDetails.iris(mobile.getText().trim());
            else d = PaymentDetails.card(pan.getText(), exp.getText(), new String(cvv.getPassword()), holder.getText());
            var req = new PaymentController.PaymentRequest(d, invoice.isSelected(), bName.getText(), bAddr.getText(), company.getText(), vat.getText(),
                    taxOffice.getText(), save.isSelected() && method.getSelectedIndex() == 0);
            pay.setEnabled(false);
            progress.setText("Επεξεργασία πληρωμής…");
            // σε αποτυχία: μήνυμα από το Ui.background και νέα προσπάθεια όσο διαρκεί η δέσμευση (FR-PAY-07/08)
            progress.setForeground(Ui.MUTED);
            Ui.background(this, () -> s.payments.pay(customerId, booking.getBookingCode(), req), this::onOutcome,
                    msg -> { progress.setForeground(Ui.BAD); progress.setText("⚠ " + msg); },
                    () -> { pay.setEnabled(true); progress.setText(" "); });
        });

        JPanel p = new JPanel(new BorderLayout(8, 8));
        p.setOpaque(false);
        p.setBorder(new javax.swing.border.EmptyBorder(8, 8, 8, 8));
        p.add(Ui.label("Ποσό πληρωμής: " + Ui.money(booking.getTotalAmount()), 20f, Font.BOLD, Ui.ACCENT), BorderLayout.NORTH);
        JPanel center = new JPanel(new GridLayout(1, 2, 12, 0));
        center.setOpaque(false);
        JPanel left = Ui.card(new BorderLayout(0, 6));
        left.add(Ui.label("Στοιχεία χρέωσης", 16f, Font.BOLD, Ui.ACCENT), BorderLayout.NORTH);
        JPanel billing = Ui.form("Τύπος Παραστατικού", Ui.flow(receipt, invoice), "Ονοματεπώνυμο χρέωσης", bName, "Διεύθυνση", bAddr,
                "Επωνυμία (τιμολόγιο)", company, "ΑΦΜ (τιμολόγιο)", vat, "ΔΟΥ", taxOffice);
        billing.setOpaque(false);
        left.add(billing, BorderLayout.CENTER);
        JPanel methodBox = new JPanel(new BorderLayout());
        methodBox.add(Ui.form("Μέθοδος Πληρωμής", method), BorderLayout.NORTH);
        methodBox.add(methodCards, BorderLayout.CENTER);
        methodBox.setOpaque(false);
        JPanel right = Ui.card(new BorderLayout());
        right.add(Ui.label("Μέσο πληρωμής", 16f, Font.BOLD, Ui.ACCENT), BorderLayout.NORTH);
        right.add(methodBox, BorderLayout.CENTER);
        JPanel l2 = new JPanel(new BorderLayout()); l2.setOpaque(false); l2.add(left, BorderLayout.NORTH);
        JPanel r2 = new JPanel(new BorderLayout()); r2.setOpaque(false); r2.add(right, BorderLayout.NORTH);
        center.add(l2);
        center.add(r2);
        JPanel south = Ui.flow(pay, progress, new JLabel("<html><small>Δοκιμαστικές κάρτες: 4000 0000 0000 0002 / 5100 0000 0000 0008 (έγκριση), "
                + "…9904 (ανεπαρκές υπόλοιπο), …0069 (ληγμένη), …0028 (άρνηση τράπεζας)</small></html>"));
        south.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, 8));
        stack.setOpaque(false);
        stack.add(center, BorderLayout.CENTER);
        stack.add(south, BorderLayout.SOUTH);
        p.add(stack, BorderLayout.CENTER);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(p, BorderLayout.NORTH);
        setContent(wrap);
    }

    private void onOutcome(PaymentController.PayOutcome o) {
        if (o.outcome() == PaymentController.Outcome.CONFIRMED) {
            onConfirmed.accept(o.booking());
        } else {
            showWaiting(o.message());
        }
    }

    /** IRIS: αναμονή έγκρισης με έλεγχο κάθε 3'' (polling) χωρίς να μπλοκάρει η διεπαφή. */
    private void showWaiting(String msg) {
        JLabel status = new JLabel(msg);
        status.setFont(status.getFont().deriveFont(Font.BOLD, 18f));
        JLabel detail = new JLabel("Έλεγχος κατάστασης κάθε 3 δευτερόλεπτα…");
        JLabel hold = new JLabel("Οι θέσεις σας παραμένουν δεσμευμένες όσο εκκρεμεί η πληρωμή.");
        JPanel sandbox = Ui.flow(new JLabel("Δοκιμή (sandbox – ρόλος πελάτη στην εφαρμογή της τράπεζας):"),
                Ui.button("Αποδοχή", () -> sandbox(true)), Ui.button("Απόρριψη", () -> sandbox(false)));
        sandbox.setBorder(BorderFactory.createTitledBorder("Εργαλείο επίδειξης"));
        JPanel c = Ui.card(new GridLayout(0, 1, 4, 6));
        c.add(Ui.label("⏳ Αναμονή έγκρισης IRIS – " + Ui.money(booking.getTotalAmount()), 20f, Font.BOLD, Ui.ACCENT));
        c.add(status); c.add(detail); c.add(hold);
        sandbox.setOpaque(false);
        c.add(sandbox);
        c.add(Ui.flow(Ui.button("Συνέχεια αργότερα (ο έλεγχος συνεχίζεται αυτόματα)", () -> { stop(); onLater.run(); })));
        ((JComponent) c.getComponent(c.getComponentCount() - 1)).setOpaque(false);
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(new javax.swing.border.EmptyBorder(8, 8, 8, 8));
        p.add(c, BorderLayout.NORTH);
        setContent(p);
        poll = new Timer(3000, e -> {
            if (checking) return;
            checking = true;
            new SwingWorker<PaymentController.PayOutcome, Void>() {
                protected PaymentController.PayOutcome doInBackground() { return s.payments.checkPending(booking.getBookingCode()); }
                protected void done() {
                    checking = false;
                    try {
                        PaymentController.PayOutcome o = get();
                        if (o.outcome() == PaymentController.Outcome.CONFIRMED) { poll.stop(); onConfirmed.accept(o.booking()); }
                        else if (o.message() != null) detail.setText(o.message() + " · " + Ui.TIME.format(java.time.LocalTime.now()));
                    } catch (Exception ex) {
                        poll.stop();
                        Ui.error(PaymentPanel.this, ex);
                        showForm();    // απόρριψη/λήξη: νέα προσπάθεια (π.χ. με κάρτα) όσο διαρκεί η δέσμευση
                    }
                }
            }.execute();
        });
        poll.start();
    }

    private void sandbox(boolean approve) {
        Booking b = s.bookings.booking(booking.getBookingCode());
        if (b.getPendingPaymentId() == null) return;
        Ui.background(this, () -> {
            try { return ((ErmisGateAdapter) s.ctx.payments.getAdapter(ErmisGateAdapter.NAME)).sandboxIris(b.getPendingPaymentId(), approve); }
            catch (Exception e) { throw new BusinessException("Sandbox: " + e.getMessage()); }
        }, x -> { });
    }

}
