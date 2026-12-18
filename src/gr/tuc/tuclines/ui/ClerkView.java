package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.CheckInController;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;

/** UC-13: Ψηφιακό check-in επιβατών και οχημάτων (Υπάλληλος Λιμένα). */
public class ClerkView extends JPanel implements MainFrame.Refreshable {
    private final AppServices s;
    private final JTextField query = new JTextField(16);
    private final JLabel info = new JLabel(" ");
    private final Ui.Model tickets = new Ui.Model("Εισιτήριο", "Τύπος", "Στοιχεία", "Θέση / Πινακίδα", "Έκπτωση", "Δικαιολογητικό", "Check-in");
    private final JTable table = Ui.table(tickets);
    private final Ui.Model departures = new Ui.Model("Δρομολόγιο", "Γραμμή", "Αναχώρηση", "Πλοίο", "Κατάσταση");
    private final JTable depTable = Ui.table(departures);
    private CheckInController.Lookup current;

    public ClerkView(AppServices s) {
        super(new BorderLayout(8, 8));
        this.s = s;
        JButton find = Ui.button("Αναζήτηση", this::lookup);
        query.addActionListener(e -> lookup());
        JPanel top = new JPanel(new BorderLayout());
        top.add(Ui.title("Ψηφιακό Check-in"), BorderLayout.NORTH);
        top.add(Ui.flow(new JLabel("Κωδικός κράτησης ή e-ticket (σάρωση)"), query, find), BorderLayout.CENTER);
        top.add(info, BorderLayout.SOUTH);
        JPanel center = new JPanel(new BorderLayout());
        center.add(new JScrollPane(table), BorderLayout.CENTER);
        center.add(Ui.flow(Ui.button("Check-in επιβάτη", this::passenger), Ui.button("Check-in οχήματος", this::vehicle)), BorderLayout.SOUTH);
        JPanel deps = new JPanel(new BorderLayout());
        deps.add(new JLabel("  Σημερινές αναχωρήσεις"), BorderLayout.NORTH);
        deps.add(new JScrollPane(depTable), BorderLayout.CENTER);
        deps.setPreferredSize(new Dimension(1000, 220));
        add(top, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);
        add(deps, BorderLayout.SOUTH);
        refresh();
    }

    @Override public void refresh() {
        departures.clear();
        LocalDate today = s.ctx.now().toLocalDate();
        for (Trip t : s.ops.tripsOn(today))
            departures.add(t, t.getTripId(), t.getFromPort() + " → " + t.getToPort(), Ui.dt(t.effectiveDeparture()), t.getShipCode(), t.getStatus().name());
        departures.done();
        if (current != null) lookup();
    }

    private void lookup() {
        Ui.act(this, () -> {
            current = s.checkIn.find(query.getText());
            Booking b = current.booking();
            Trip t = current.trip();
            info.setText("  Κράτηση " + b.getBookingCode() + " · " + b.getStatus() + " · " + t.getFromPort() + " → " + t.getToPort() + " " + Ui.dt(t.effectiveDeparture())
                    + " · δρομολόγιο " + t.getStatus() + (b.isAgencyBooking() ? " · πρακτορείο " + b.getAgencyCode() : ""));
            tickets.clear();
            for (PassengerTicket p : b.getPassengerTickets())
                tickets.add(p, p.getTicketNumber(), "Επιβάτης", (p.isPlaceholder() ? "(χωρίς στοιχεία)" : p.getFullName() + " · " + p.getBirthDate()
                                + (p.getIdOrPassportNumber() == null ? "" : " · " + p.getIdOrPassportNumber())) + (p.isActive() ? "" : " [ΑΚΥΡΩΜΕΝΟ]"),
                        p.isInfantWithoutSeat() ? "βρέφος" : p.getAccommodation().label + " " + (p.getSeatOrCabinNumber() == null ? "" : p.getSeatOrCabinNumber()),
                        p.getDiscountType().label, p.getDiscountDocNumber() == null ? "" : p.getDiscountDocNumber(), p.isCheckedIn() ? "✔" : "");
            for (VehicleTicket v : b.getVehicleTickets())
                tickets.add(v, v.getTicketNumber(), "Όχημα", v.getCategory().label + (v.isActive() ? "" : " [ΑΚΥΡΩΜΕΝΟ]"), v.getLicensePlate(), "", "", v.isCheckedIn() ? "✔" : "");
            tickets.done();
        });
    }

    private void passenger() {
        if (!(tickets.ref(table) instanceof PassengerTicket p)) { Ui.info(this, "Επιλέξτε επιβάτη"); return; }
        JCheckBox id = new JCheckBox("Η ταυτοπροσωπία επιβεβαιώθηκε (" + p.getIdOrPassportNumber() + ")");
        JCheckBox doc = new JCheckBox("Το δικαιολογητικό έκπτωσης επιβεβαιώθηκε (" + p.getDiscountType().label + " " + (p.getDiscountDocNumber() == null ? "" : p.getDiscountDocNumber()) + ")");
        doc.setEnabled(p.getDiscountType().needsDocument);
        if (JOptionPane.showConfirmDialog(this, Ui.form("", id, "", doc), "Check-in " + p.getFullName(), JOptionPane.OK_CANCEL_OPTION) == 0)
            Ui.act(this, () -> { s.checkIn.checkInPassenger(current.booking().getBookingCode(), p.getTicketNumber(), id.isSelected(), doc.isSelected()); lookup(); });
    }

    private void vehicle() {
        if (!(tickets.ref(table) instanceof VehicleTicket v)) { Ui.info(this, "Επιλέξτε όχημα"); return; }
        JTextField plate = new JTextField(12);
        JCheckBox cat = new JCheckBox("Η κατηγορία αντιστοιχεί (" + v.getCategory().label + ")");
        if (JOptionPane.showConfirmDialog(this, Ui.form("Πινακίδα που ελέγχθηκε", plate, "", cat), "Check-in οχήματος", JOptionPane.OK_CANCEL_OPTION) == 0)
            Ui.act(this, () -> { s.checkIn.checkInVehicle(current.booking().getBookingCode(), v.getTicketNumber(), plate.getText(), cat.isSelected()); lookup(); });
    }
}
