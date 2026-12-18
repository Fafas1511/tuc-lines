package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * UC-09 (Οι κρατήσεις μου, e-tickets) και UC-07 (Ακύρωση). Κάθε κράτηση είναι κάρτα με τις ενέργειες που
 * επιτρέπονται στην κατάστασή της, ώστε ο πελάτης να μη χρειάζεται «επιλογή γραμμής + κουμπί».
 */
public class MyBookingsPanel extends JPanel implements MainFrame.Refreshable {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy · HH:mm", Locale.forLanguageTag("el"));
    private final AppServices s;
    private final String customerId;
    private final Ui.Stack list = new Ui.Stack();

    public MyBookingsPanel(AppServices s, String customerId) {
        super(new BorderLayout());
        this.s = s; this.customerId = customerId;
        setBackground(Ui.PAGE);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(8, 8, 0, 8));
        head.add(Ui.title("Οι κρατήσεις μου"), BorderLayout.WEST);
        add(head, BorderLayout.NORTH);
        add(Ui.scroll(list), BorderLayout.CENTER);
        refresh();
    }

    @Override public void refresh() {
        list.removeAll();
        List<Booking> all = s.bookings.myBookings(customerId);
        List<Booking> active = all.stream().filter(this::isCurrent).toList();
        List<Booking> past = all.stream().filter(b -> !isCurrent(b)).toList();
        section("Ενεργές κρατήσεις", active, "Δεν έχετε ενεργές κρατήσεις. Βρείτε δρομολόγιο από την «Αναζήτηση Δρομολογίων».");
        section("Ιστορικό", past, null);
        list.revalidate();
        list.repaint();
    }

    private boolean isCurrent(Booking b) {
        Trip t = s.bookings.trip(b.getTripId());
        return (b.getStatus() == BookingStatus.PENDING_PAYMENT || b.getStatus() == BookingStatus.CONFIRMED || b.getStatus() == BookingStatus.CHECKED_IN)
                && t != null && t.getStatus() != TripStatus.COMPLETED && t.getStatus() != TripStatus.CANCELLED;
    }

    private void section(String title, List<Booking> items, String empty) {
        if (items.isEmpty() && empty == null) return;
        JLabel h = Ui.label(title, 16f, Font.BOLD, Ui.ACCENT);
        h.setBorder(new EmptyBorder(6, 4, 2, 4));
        list.addCard(h);
        if (items.isEmpty()) {
            JLabel l = Ui.label(empty, 15f, Font.PLAIN, Ui.MUTED);
            l.setBorder(new EmptyBorder(6, 8, 12, 8));
            list.addCard(l);
        }
        for (Booking b : items) list.addCard(card(b));
    }

    private JComponent card(Booking b) {
        Trip t = s.bookings.trip(b.getTripId());
        JPanel card = Ui.card(new BorderLayout(18, 0));

        JPanel left = new JPanel(new GridLayout(0, 1, 0, 4));
        left.setOpaque(false);
        left.add(Ui.label(b.getBookingCode(), 20f, Font.BOLD, Color.DARK_GRAY));
        JPanel chipRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        chipRow.setOpaque(false);
        chipRow.add(Ui.chip(Ui.status(b.getStatus()), Color.WHITE, Ui.statusColor(b.getStatus())));
        left.add(chipRow);
        card.add(left, BorderLayout.WEST);

        JPanel mid = new JPanel(new GridLayout(0, 1, 0, 3));
        mid.setOpaque(false);
        if (t != null) {
            mid.add(Ui.label(port(t.getFromPort()) + " → " + port(t.getToPort()) + "   " + cap(WHEN.format(t.effectiveDeparture())), 17f, Font.BOLD, Ui.ACCENT));
            String note = t.getStatus() == TripStatus.CANCELLED ? "Το δρομολόγιο ακυρώθηκε" + (t.getCancelReason() == null ? "" : ": " + t.getCancelReason())
                    : t.getDelayMinutes() > 0 ? "Καθυστέρηση " + t.getDelayMinutes() + "' (αρχική ώρα " + Ui.TIME.format(t.getDepartureDateTime()) + ")" : null;
            if (note != null) mid.add(Ui.label("⚠ " + note, 14f, Font.BOLD, Ui.WARN));
        }
        String who = String.join(", ", b.activePassengers().stream().map(p -> p.isPlaceholder() ? "—" : p.getFullName()).toList());
        int np = b.activePassengers().size(), nv = b.activeVehicles().size();
        mid.add(Ui.label(np + (np == 1 ? " επιβάτης" : " επιβάτες") + (who.isEmpty() ? "" : ": " + who)
                + (nv == 0 ? "" : " · " + nv + (nv == 1 ? " όχημα" : " οχήματα")), 14f, Font.PLAIN, Color.DARK_GRAY));
        String money = "Σύνολο " + Ui.money(b.getTotalAmount());
        if (b.getRefundedAmount().signum() > 0)
            money += " · Επιστροφή " + Ui.money(b.getRefundedAmount()) + (b.getPendingRefundAmount().signum() > 0 ? " (σε εξέλιξη)" : "");
        if (b.getStatus() == BookingStatus.PENDING_PAYMENT)
            money += b.getPendingPaymentId() != null ? " · Εκκρεμεί έγκριση IRIS" : " · Πληρώστε έως " + Ui.TIME.format(b.getExpiresAt());
        mid.add(Ui.label(money, 14f, Font.PLAIN, Ui.MUTED));
        card.add(mid, BorderLayout.CENTER);

        JPanel actions = new JPanel(new GridLayout(0, 1, 0, 6));
        actions.setOpaque(false);
        switch (b.getStatus()) {
            case PENDING_PAYMENT -> {
                actions.add(Ui.primary(b.getPendingPaymentId() != null ? "Κατάσταση πληρωμής" : "Ολοκλήρωση πληρωμής", () -> pay(b)));
                if (b.getPendingPaymentId() == null) actions.add(Ui.button("Ακύρωση δέσμευσης", () -> abandon(b)));
            }
            case CONFIRMED -> {
                actions.add(Ui.primary("e-tickets", () -> tickets(b)));
                if (t != null && t.getStatus() != TripStatus.DEPARTED) actions.add(Ui.button("Ακύρωση…", () -> cancel(b)));
            }
            case CHECKED_IN, COMPLETED, NO_SHOW -> actions.add(Ui.button("e-tickets", () -> tickets(b)));
            default -> { }
        }
        card.add(actions, BorderLayout.EAST);
        return card;
    }

    private void tickets(Booking b) {
        String text = s.bookings.eTickets(b.getBookingCode());
        JTextArea a = new JTextArea(text, 24, 80);
        a.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        a.setEditable(false);
        Object[] options = {"Αποθήκευση", "Κλείσιμο"};
        if (JOptionPane.showOptionDialog(this, new JScrollPane(a), "e-tickets " + b.getBookingCode(), JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0) PaymentDialog.saveTickets(this, b.getBookingCode(), text);
    }

    private void pay(Booking b) {
        new PaymentDialog(SwingUtilities.getWindowAncestor(this), s, customerId, s.bookings.booking(b.getBookingCode())).setVisible(true);
        refresh();
    }

    private void abandon(Booking b) {
        if (!Ui.confirm(this, "Να ακυρωθεί η δέσμευση " + b.getBookingCode() + "; Οι θέσεις θα αποδεσμευτούν.")) return;
        Ui.act(this, () -> s.bookings.abandon(customerId, b.getBookingCode()));
        refresh();
    }

    private void cancel(Booking b) {
        new CancelDialog(SwingUtilities.getWindowAncestor(this), s, customerId, s.bookings.booking(b.getBookingCode())).setVisible(true);
        refresh();
    }
    private String port(String code) { return s.ctx.db.read(() -> s.ctx.db.ports.find(code).map(Port::getName).orElse(code)); }
    private static String cap(String x) { return x.isEmpty() ? x : Character.toUpperCase(x.charAt(0)) + x.substring(1); }
}
