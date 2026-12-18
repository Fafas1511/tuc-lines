package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.CancellationController;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.*;
import java.util.List;

/**
 * UC-07: Ακύρωση & Προβολή Επιστροφής. Το ποσό επιστροφής υπολογίζεται ζωντανά σε κάθε αλλαγή επιλογής (FR-CANC-03).
 * Οι κανόνες εφαρμόζονται ήδη στην επιλογή: μια καμπίνα είναι ένα στοιχείο (ακυρώνεται ολόκληρη) και όταν επιλέγεται
 * ο οδηγός ενός οχήματος επιλέγεται αυτόματα και το όχημα.
 */
public class CancelDialog extends JDialog {
    private final AppServices s;
    private final String customerId;
    private final Booking booking;
    private final JRadioButton whole = new JRadioButton("Ολόκληρη την κράτηση", true), part = new JRadioButton("Μόνο ορισμένους επιβάτες / οχήματα");
    private final List<Item> items = new ArrayList<>();
    private final JLabel amount = Ui.label(" ", 26f, Font.BOLD, Ui.ACCENT), explain = Ui.label(" ", 14f, Font.PLAIN, Ui.MUTED),
            error = Ui.label(" ", 14f, Font.BOLD, Ui.BAD);
    private final JButton confirm = Ui.primary("Επιβεβαίωση Ακύρωσης", this::confirm);
    private final JPanel lines = new JPanel(new GridLayout(0, 1));
    private final JRadioButton toOriginal = new JRadioButton("Στο αρχικό μέσο πληρωμής", true),
            toWallet = new JRadioButton("Στο πορτοφόλι TUC Lines (άμεσα, για επόμενη κράτηση)");
    private boolean updating;

    /** Ένα επιλέξιμο στοιχείο: επιβάτης, ολόκληρη καμπίνα ή όχημα. */
    private record Item(JCheckBox box, List<Ticket> tickets, Integer driverIndex) { }
    /** Οχήματα που επιλέχθηκαν αυτόματα επειδή ακυρώθηκε ο οδηγός τους (ξε-επιλέγονται αν ξε-επιλεγεί ο οδηγός). */
    private final Set<JCheckBox> autoSelected = new HashSet<>();

    public CancelDialog(Window owner, AppServices s, String customerId, Booking b) {
        super(owner, "Ακύρωση κράτησης " + b.getBookingCode(), ModalityType.APPLICATION_MODAL);
        this.s = s; this.customerId = customerId; this.booking = b;
        Trip t = s.bookings.trip(b.getTripId());

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Ui.PAGE);
        root.setBorder(new EmptyBorder(12, 12, 12, 12));
        JPanel head = Ui.card(new GridLayout(0, 1, 0, 2));
        head.add(Ui.label("Ακύρωση κράτησης " + b.getBookingCode(), 20f, Font.BOLD, Ui.ACCENT));
        head.add(Ui.label(s.ctx.db.read(() -> s.ctx.db.ports.find(t.getFromPort()).map(Port::getName).orElse(t.getFromPort())) + " → "
                + s.ctx.db.read(() -> s.ctx.db.ports.find(t.getToPort()).map(Port::getName).orElse(t.getToPort())) + " · " + Ui.dt(t.effectiveDeparture()) + " · πληρώθηκαν " + Ui.money(b.getTotalAmount()),
                15f, Font.PLAIN, Color.DARK_GRAY));
        root.add(head, BorderLayout.NORTH);

        ButtonGroup g = new ButtonGroup();
        g.add(whole); g.add(part);
        whole.setOpaque(false); part.setOpaque(false);
        JPanel choose = Ui.card(new BorderLayout(0, 6));
        choose.add(Ui.flow(whole, part), BorderLayout.NORTH);
        JPanel boxes = new JPanel(new GridLayout(0, 1, 0, 2));
        boxes.setOpaque(false);
        buildItems(b, boxes);
        JPanel boxesTop = new JPanel(new BorderLayout());
        boxesTop.setOpaque(false);
        boxesTop.add(boxes, BorderLayout.NORTH);
        choose.add(boxesTop, BorderLayout.CENTER);
        root.add(choose, BorderLayout.CENTER);

        JPanel result = Ui.card(new BorderLayout(10, 4));
        JPanel left = new JPanel(new GridLayout(0, 1));
        left.setOpaque(false);
        left.add(Ui.label("Ποσό Επιστροφής", 14f, Font.PLAIN, Ui.MUTED));
        left.add(amount);
        left.add(explain);
        left.add(error);
        result.add(left, BorderLayout.WEST);
        lines.setOpaque(false);
        result.add(lines, BorderLayout.CENTER);
        ButtonGroup dest = new ButtonGroup();
        dest.add(toOriginal); dest.add(toWallet);
        toOriginal.setOpaque(false); toWallet.setOpaque(false);
        boolean paidByWallet = "WALLET".equals(b.getPaymentProvider());
        if (paidByWallet) toOriginal.setText("Στο πορτοφόλι TUC Lines (εκεί έγινε η πληρωμή)");
        toWallet.setVisible(!paidByWallet);
        JPanel destPanel = new JPanel(new GridLayout(0, 1));
        destPanel.setOpaque(false);
        destPanel.add(Ui.label("Πού να γίνει η επιστροφή;", 13f, Font.PLAIN, Ui.MUTED));
        destPanel.add(toOriginal);
        destPanel.add(toWallet);
        result.add(destPanel, BorderLayout.SOUTH);
        JPanel btns = new JPanel(new GridLayout(0, 1, 0, 6));
        btns.setOpaque(false);
        btns.add(confirm);
        btns.add(Ui.button("Πίσω", this::dispose));
        result.add(btns, BorderLayout.EAST);
        root.add(result, BorderLayout.SOUTH);

        whole.addActionListener(e -> update());
        part.addActionListener(e -> update());
        setContentPane(root);
        setSize(920, 640);
        setLocationRelativeTo(owner);
        update();
    }

    private void buildItems(Booking b, JPanel boxes) {
        Map<String, List<PassengerTicket>> cabins = new LinkedHashMap<>();
        for (PassengerTicket p : b.activePassengers())
            if (p.getAccommodation() != null && p.getAccommodation().isCabin() && p.getSeatOrCabinNumber() != null)
                cabins.computeIfAbsent(p.getSeatOrCabinNumber(), k -> new ArrayList<>()).add(p);
        Set<String> done = new HashSet<>();
        for (PassengerTicket p : b.activePassengers()) {
            if (done.contains(p.getTicketNumber())) continue;
            List<PassengerTicket> group = p.getSeatOrCabinNumber() != null && cabins.containsKey(p.getSeatOrCabinNumber()) && p.getAccommodation().isCabin()
                    ? cabins.get(p.getSeatOrCabinNumber()) : List.of(p);
            group.forEach(x -> done.add(x.getTicketNumber()));
            String text = group.size() > 1 || p.getAccommodation() != null && p.getAccommodation().isCabin()
                    ? p.getAccommodation().label + " " + p.getSeatOrCabinNumber() + " (ολόκληρη): " + String.join(", ", group.stream().map(PassengerTicket::getFullName).toList())
                    : p.describe();
            add(boxes, text, new ArrayList<>(group), null);
        }
        for (VehicleTicket v : b.activeVehicles()) {
            String driver = v.getDriverIndex() == null ? "" : " – οδηγός " + b.getPassengerTickets().get(v.getDriverIndex()).getFullName();
            add(boxes, v.describe() + driver, List.of(v), v.getDriverIndex());
        }
    }
    private void add(JPanel boxes, String text, List<Ticket> tickets, Integer driver) {
        JCheckBox cb = new JCheckBox(text);
        cb.setOpaque(false);
        cb.addActionListener(e -> update());
        items.add(new Item(cb, tickets, driver));
        boxes.add(cb);
    }

    /** Ζωντανός υπολογισμός: εφαρμογή κανόνων επιλογής και νέα προεπισκόπηση της επιστροφής. */
    private void update() {
        if (updating) return;
        updating = true;
        try {
            boolean partial = part.isSelected();
            // Όχημα του οποίου ο οδηγός ακυρώνεται: επιλέγεται υποχρεωτικά
            for (Item it : items) {
                it.box().setEnabled(partial);
                if (!partial) it.box().setSelected(true);
            }
            if (!partial) autoSelected.clear();
            if (partial) for (Item v : items) {
                if (v.driverIndex() == null) continue;
                boolean driverOut = items.stream().anyMatch(p -> p.box().isSelected() && p.tickets().stream().anyMatch(x -> x instanceof PassengerTicket pt && pt.getIndex() == v.driverIndex()));
                if (driverOut) {
                    if (!v.box().isSelected()) autoSelected.add(v.box());
                    v.box().setSelected(true);
                    v.box().setEnabled(false);
                    v.box().setToolTipText("Ο οδηγός ακυρώνεται – ακυρώνεται και το όχημα");
                } else {
                    if (autoSelected.remove(v.box())) v.box().setSelected(false);
                    v.box().setToolTipText(null);
                }
            }
            Set<String> chosen = new HashSet<>();
            for (Item it : items) if (it.box().isSelected()) it.tickets().forEach(x -> chosen.add(x.getTicketNumber()));
            lines.removeAll();
            if (chosen.isEmpty()) {
                amount.setText("—"); explain.setText(" "); error.setText("Επιλέξτε τι θα ακυρωθεί"); confirm.setEnabled(false);
            } else {
                try {
                    CancellationController.RefundPreview p = s.cancellations.preview(customerId, booking.getBookingCode(), partial ? chosen : null);
                    amount.setText(Ui.money(p.total()));
                    explain.setText(p.explanation());
                    error.setText(" ");
                    for (var l : p.lines()) lines.add(Ui.label(l.ticket().getTicketNumber() + "  " + shortDesc(l.ticket()) + "  →  " + Ui.money(l.refund()), 13f, Font.PLAIN, Color.DARK_GRAY));
                    confirm.setEnabled(true);
                } catch (RuntimeException e) {
                    amount.setText("—"); explain.setText(" ");
                    error.setText(e.getMessage());
                    confirm.setEnabled(false);
                }
            }
            lines.revalidate();
            lines.repaint();
        } finally {
            updating = false;
        }
    }
    private static String shortDesc(Ticket t) {
        String d = t.describe();
        return d.length() > 40 ? d.substring(0, 39) + "…" : d;
    }

    private void confirm() {
        Set<String> chosen = null;
        if (part.isSelected()) {
            chosen = new HashSet<>();
            for (Item it : items) if (it.box().isSelected()) for (Ticket x : it.tickets()) chosen.add(x.getTicketNumber());
        }
        Set<String> sel = chosen;
        confirm.setEnabled(false);
        boolean wallet = toWallet.isSelected();
        Ui.background(this, () -> s.cancellations.confirm(customerId, booking.getBookingCode(), sel, wallet), this::done, () -> { });
    }

    private void done(CancellationController.RefundPreview p) {
        boolean pending = s.cancellations.refundPending(booking.getBookingCode());
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.PAGE);
        root.setBorder(new EmptyBorder(12, 12, 12, 12));
        JPanel c = Ui.card(new GridLayout(0, 1, 0, 8));
        c.add(Ui.label("✔ Η ακύρωση ολοκληρώθηκε", 22f, Font.BOLD, Ui.OK));
        c.add(Ui.label(p.total().signum() == 0 ? "Δεν προκύπτει επιστροφή χρημάτων (" + p.explanation() + ")."
                : toWallet.isSelected() || "WALLET".equals(booking.getPaymentProvider())
                ? "Πιστώθηκαν " + Ui.money(p.total()) + " στο πορτοφόλι σας (νέο υπόλοιπο " + Ui.money(s.payments.walletBalance(customerId)) + ")."
                : pending ? "Η επιστροφή " + Ui.money(p.total()) + " θα εκτελεστεί αυτόματα μόλις απαντήσει ο πάροχος πληρωμών."
                : "Επιστρέφονται " + Ui.money(p.total()) + " στο αρχικό μέσο πληρωμής.", 16f, Font.PLAIN, Color.DARK_GRAY));
        c.add(Ui.label("Οι θέσεις αποδεσμεύτηκαν και θα λάβετε επιβεβαίωση στο κανάλι ενημέρωσής σας.", 14f, Font.PLAIN, Ui.MUTED));
        c.add(Ui.flow(Ui.primary("Κλείσιμο", this::dispose)));
        root.add(c, BorderLayout.NORTH);
        setContentPane(root);
        revalidate();
        repaint();
    }
}
