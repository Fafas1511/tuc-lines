package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.AccommodationType;
import gr.tuc.tuclines.model.Port;
import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;
import gr.tuc.tuclines.model.VehicleCategory;
import gr.tuc.tuclines.service.BookingController;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** UC-01: Αναζήτηση Δρομολογίων & Διαθεσιμότητας – αποτελέσματα ως κάρτες ανά δρομολόγιο, ομαδοποιημένες ανά ημέρα. */
public class SearchPanel extends JPanel implements MainFrame.Refreshable {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.forLanguageTag("el"));
    private final AppServices s;
    private final MainFrame frame;
    private final String customerId;
    private final JComboBox<Port> from = new JComboBox<>(), to = new JComboBox<>();
    private final JTextField date = new JTextField(10);
    private final JSpinner pax = new JSpinner(new SpinnerNumberModel(1, 1, 9, 1)), veh = new JSpinner(new SpinnerNumberModel(0, 0, 9, 1));
    private final Ui.Stack results = new Ui.Stack();
    private final JLabel status = Ui.label(" ", 15f, Font.PLAIN, Ui.MUTED);

    public SearchPanel(AppServices s, MainFrame frame, String customerId) {
        super(new BorderLayout());
        this.s = s; this.frame = frame; this.customerId = customerId;
        setBackground(Ui.PAGE);
        List<Port> ports = s.ctx.db.read(() -> s.ctx.db.ports.findWhere(Port::isActive));
        for (Port p : ports) { from.addItem(p); to.addItem(p); }
        if (ports.size() > 1) to.setSelectedIndex(1);
        date.setText(Ui.date(s.ctx.now().toLocalDate()));
        JButton swap = Ui.button("⇄", () -> { Object a = from.getSelectedItem(); from.setSelectedItem(to.getSelectedItem()); to.setSelectedItem(a); });
        swap.setToolTipText("Αντιστροφή λιμανιών");

        JPanel form = Ui.card(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 6, 2, 6);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        Object[][] cols = {{"Λιμάνι Αναχώρησης", from}, {" ", swap}, {"Λιμάνι Άφιξης", to}, {"Ημερομηνία", date}, {"Επιβάτες", pax}, {"Οχήματα", veh}};
        for (int i = 0; i < cols.length; i++) {
            c.gridx = i; c.gridy = 0; c.weightx = 0;
            form.add(Ui.label((String) cols[i][0], 13f, Font.PLAIN, Ui.MUTED), c);
            c.gridy = 1; c.weightx = i == 0 || i == 2 ? 1 : 0;
            form.add((Component) cols[i][1], c);
        }
        c.gridx = cols.length; c.gridy = 1; c.weightx = 0;
        JButton go = Ui.primary("Αναζήτηση", this::refresh);
        form.add(go, c);

        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.setBorder(new EmptyBorder(8, 8, 0, 8));
        north.add(Ui.title("Πού θέλετε να ταξιδέψετε;"), BorderLayout.NORTH);
        north.add(form, BorderLayout.CENTER);
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        statusRow.setOpaque(false);
        statusRow.add(status);
        north.add(statusRow, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);
        add(Ui.scroll(results), BorderLayout.CENTER);
        showHint("Επιλέξτε λιμάνια και ημερομηνία και πατήστε «Αναζήτηση».");
    }

    @Override public void refresh() {
        Ui.act(this, () -> {
            LocalDate d = Ui.parseDate(date.getText(), "Ημερομηνία");
            String f = ((Port) from.getSelectedItem()).getPortCode(), t = ((Port) to.getSelectedItem()).getPortCode();
            int p = (Integer) pax.getValue(), v = (Integer) veh.getValue();
            List<BookingController.TripOffer> offers = s.bookings.search(f, t, d, p, v);
            results.removeAll();
            LocalDate shownDay = null;
            for (var o : offers) {
                LocalDate day = o.trip().getDepartureDateTime().toLocalDate();
                if (!day.equals(shownDay)) {
                    JLabel h = Ui.label(cap(DAY.format(day)), 16f, Font.BOLD, Ui.ACCENT);
                    h.setBorder(new EmptyBorder(6, 4, 2, 4));
                    results.addCard(h);
                    shownDay = day;
                }
                results.addCard(tripCard(o, p, v));
            }
            if (offers.isEmpty()) showHint("Δεν υπάρχουν διαθέσιμα δρομολόγια για τα κριτήρια (FR-SRCH-04). Δοκιμάστε άλλη ημερομηνία.");
            status.setText(offers.isEmpty() ? " " : offers.size() + (offers.size() == 1 ? " δρομολόγιο" : " δρομολόγια") + " για " + ((Port) from.getSelectedItem()).getName() + " → "
                    + ((Port) to.getSelectedItem()).getName() + " (επιλεγμένη και επόμενη ημέρα)");
            results.revalidate();
            results.repaint();
        });
    }

    private void showHint(String text) {
        results.removeAll();
        JLabel l = Ui.label(text, 16f, Font.PLAIN, Ui.MUTED);
        l.setBorder(new EmptyBorder(30, 10, 30, 10));
        results.addCard(l);
        results.revalidate();
        results.repaint();
    }

    /** Κάρτα δρομολογίου: ώρες, πλοίο, διαθεσιμότητα ανά κατηγορία, τιμή «από» και «Επιλογή». */
    private JComponent tripCard(BookingController.TripOffer o, int passengers, int vehicles) {
        Trip t = o.trip();
        JPanel card = Ui.card(new BorderLayout(18, 0));

        JPanel times = new JPanel(new GridLayout(0, 1));
        times.setOpaque(false);
        times.add(Ui.label(Ui.TIME.format(t.effectiveDeparture()) + "  →  " + Ui.TIME.format(t.effectiveArrival()), 22f, Font.BOLD, Color.DARK_GRAY));
        long mins = Duration.between(t.getDepartureDateTime(), t.getArrivalDateTime()).toMinutes();
        times.add(Ui.label(t.getFromPort() + " → " + t.getToPort() + " · " + (mins / 60) + "ω" + (mins % 60 == 0 ? "" : " " + mins % 60 + "'")
                + (t.getArrivalDateTime().toLocalDate().isAfter(t.getDepartureDateTime().toLocalDate()) ? " · άφιξη επόμενη ημέρα" : ""), 14f, Font.PLAIN, Ui.MUTED));
        card.add(times, BorderLayout.WEST);

        JPanel mid = new JPanel(new GridLayout(0, 1, 0, 4));
        mid.setOpaque(false);
        JPanel shipRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        shipRow.setOpaque(false);
        shipRow.add(Ui.label("⛴ " + (o.ship() == null ? t.getShipCode() : o.ship().getName()), 16f, Font.BOLD, Color.DARK_GRAY));
        if (o.ship() != null && o.ship().isHighSpeed()) shipRow.add(Ui.chip("Ταχύπλοο", Ui.ACCENT, Ui.ACCENT_LIGHT));
        if (t.getStatus() == TripStatus.DELAYED) shipRow.add(Ui.chip("Καθυστέρηση +" + t.getDelayMinutes() + "'", Color.WHITE, Ui.WARN));
        if (t.getStatus() == TripStatus.CHECK_IN_OPEN) shipRow.add(Ui.chip("Check-in ανοιχτό", Color.WHITE, Ui.OK));
        mid.add(shipRow);
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        for (var e : o.places().entrySet()) chips.add(avail(shortName(e.getKey()), e.getValue()));
        for (var e : o.vehicles().entrySet()) chips.add(avail(e.getKey() == VehicleCategory.CAR ? "ΙΧ" : e.getKey().label, e.getValue()));
        mid.add(chips);
        card.add(mid, BorderLayout.CENTER);

        JPanel right = new JPanel(new GridLayout(0, 1, 0, 2));
        right.setOpaque(false);
        right.add(Ui.label("από", 13f, Font.PLAIN, Ui.MUTED));
        right.add(Ui.label(Ui.money(o.fromPrice()), 22f, Font.BOLD, Ui.ACCENT));
        JButton select = Ui.primary("Επιλογή", () -> select(o, passengers, vehicles));
        if (!o.enough()) {
            select.setEnabled(false);
            select.setToolTipText("Δεν επαρκεί η διαθεσιμότητα για " + passengers + " επιβάτες / " + vehicles + " οχήματα");
        }
        right.add(select);
        card.add(right, BorderLayout.EAST);
        return card;
    }

    private static JLabel avail(String name, int free) {
        Color fg = free == 0 ? Ui.BAD : free < 10 ? Ui.WARN : Ui.OK;
        return Ui.chip(name + " " + (free == 0 ? "εξαντλήθηκε" : free), fg, new Color(0xF2F5F8));
    }
    private static String shortName(AccommodationType a) {
        return switch (a) { case DECK -> "Κατάστρωμα"; case NUMBERED_SEAT -> "Θέσεις"; case CABIN_2BED -> "Καμπ. 2κλ."; case CABIN_4BED -> "Καμπ. 4κλ."; case CABIN_4BED_BED -> "Κρεβάτια 4κλ."; };
    }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private Runnable onShowBookings = () -> { };
    public void setOnShowBookings(Runnable r) { onShowBookings = r; }

    /** Επιλογή δρομολογίου· ο επισκέπτης συνδέεται/εγγράφεται επιτόπου και η κράτηση συνεχίζει χωρίς να χαθεί η αναζήτηση. */
    private void select(BookingController.TripOffer o, int passengers, int vehicles) {
        if (customerId == null) {
            LoginDialog d = new LoginDialog(SwingUtilities.getWindowAncestor(this), s,
                    "Συνδεθείτε ή δημιουργήστε λογαριασμό για να κλείσετε το δρομολόγιο " + Ui.TIME.format(o.trip().effectiveDeparture()));
            d.setVisible(true);
            if (d.session() != null) frame.continueBooking(d.session(), criteria(), o.trip(), passengers, vehicles);
            return;
        }
        openWizard(o.trip(), passengers, vehicles);
    }

    public void openWizard(gr.tuc.tuclines.model.Trip trip, int passengers, int vehicles) {
        BookingWizard w = new BookingWizard(SwingUtilities.getWindowAncestor(this), s, customerId, trip, passengers, vehicles);
        w.setOnShowBookings(onShowBookings);
        w.setVisible(true);
        refresh();
    }

    /** Τα κριτήρια αναζήτησης, για να διατηρηθούν μετά τη σύνδεση. */
    public record Criteria(Port from, Port to, String date, int passengers, int vehicles) { }
    public Criteria criteria() {
        return new Criteria((Port) from.getSelectedItem(), (Port) to.getSelectedItem(), date.getText(), (Integer) pax.getValue(), (Integer) veh.getValue());
    }
    public void apply(Criteria c) {
        for (int i = 0; i < from.getItemCount(); i++) if (from.getItemAt(i).getPortCode().equals(c.from().getPortCode())) from.setSelectedIndex(i);
        for (int i = 0; i < to.getItemCount(); i++) if (to.getItemAt(i).getPortCode().equals(c.to().getPortCode())) to.setSelectedIndex(i);
        date.setText(c.date()); pax.setValue(c.passengers()); veh.setValue(c.vehicles());
        refresh();
    }
}
