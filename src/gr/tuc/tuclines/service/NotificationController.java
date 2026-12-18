package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.event.DomainEventListener;
import gr.tuc.tuclines.model.*;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * [PATTERN: Observer – ConcreteObserver] Ακούει τα γεγονότα κρατήσεων/δρομολογίων και ειδοποιεί αυτόματα τους
 * εμπλεκόμενους (FR-NOTIF-02..05): πελάτες στο προτιμώμενο κανάλι, πρακτορεία στο email τους, διαχειριστές
 * in-app. Κάθε ειδοποίηση καταγράφεται μόνιμα (NotificationRecord) – ο αποστολέας είναι πίσω από INotificationGateway.
 */
public class NotificationController implements DomainEventListener {
    static final DateTimeFormatter F = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final ServiceContext ctx;

    public NotificationController(ServiceContext ctx) { this.ctx = ctx; }

    @Override public void onEvent(DomainEvent e) {
        switch (e.type()) {
            case BOOKING_CONFIRMED -> booking(e.bookingCode(), b -> confirmation(b));
            case BOOKING_CANCELLED -> booking(e.bookingCode(), b -> "Ακύρωση " + scope(e) + " της κράτησης " + b.getBookingCode() + " (" + tripLine(b) + "). "
                    + "Ποσό επιστροφής: " + ServiceContext.eur((java.math.BigDecimal) e.get("refund")) + ". " + nz(e.message()));
            case BOOKING_EXPIRED -> booking(e.bookingCode(), b -> "Η προσωρινή δέσμευση " + b.getBookingCode() + " (" + tripLine(b)
                    + ") έληξε χωρίς πληρωμή και οι θέσεις αποδεσμεύτηκαν.");
            case TRIP_CHECKIN_OPENED -> tripWide(e, b -> "Υπενθύμιση: άνοιξε το check-in για το δρομολόγιο " + tripLine(b)
                    + ". Παρουσιαστείτε στο λιμάνι με ταυτότητα και τα δικαιολογητικά έκπτωσης έως 30' πριν τον απόπλου.");
            case TRIP_DELAYED -> tripWide(e, b -> "Καθυστέρηση δρομολογίου " + tripLine(b) + ": " + e.message()
                    + (Boolean.TRUE.equals(e.get("freeCancellation")) ? " Δικαιούστε δωρεάν ακύρωση με επιστροφή 100%." : ""));
            case TRIP_CANCELLED -> tripWide(e, b -> "Ακύρωση δρομολογίου " + tripLine(b) + ": " + e.message()
                    + " Η κράτηση " + b.getBookingCode() + " ακυρώθηκε και επιστρέφεται ολόκληρο το ποσό ("
                    + ServiceContext.eur(b.getRefundedAmount()) + ").");
            case TRIP_CHANGED -> tripWide(e, b -> "Αλλαγή στο δρομολόγιο " + tripLine(b) + ": " + e.message());
            case ADMIN_ALERT -> notifyAdmins(e.message());
            default -> { }
        }
    }

    private String confirmation(Booking b) {
        StringBuilder sb = new StringBuilder("Επιβεβαίωση κράτησης " + b.getBookingCode() + " – " + tripLine(b) + ". e-tickets: ");
        for (Ticket t : b.allTickets()) if (t.isActive()) sb.append(t.getTicketNumber()).append(" (").append(t.describe()).append("); ");
        sb.append("Σύνολο ").append(ServiceContext.eur(b.getTotalAmount())).append('.');
        return sb.toString();
    }

    private String scope(DomainEvent e) { return Boolean.TRUE.equals(e.get("partial")) ? "εισιτηρίων" : "ολόκληρης"; }

    private void booking(String code, java.util.function.Function<Booking, String> text) {
        ctx.db.bookings.find(code).ifPresent(b -> send(b, text.apply(b)));
    }
    /** Όλες οι ενεργές (ή μόλις ακυρωμένες λόγω δρομολογίου) κρατήσεις του δρομολογίου. */
    private void tripWide(DomainEvent e, java.util.function.Function<Booking, String> text) {
        // Το γεγονός μπορεί να ορίζει ρητά τις κρατήσεις που επηρεάστηκαν (π.χ. όσες ακυρώθηκαν μαζί με το δρομολόγιο)
        Object explicit = e.get("bookings");
        List<Booking> list = ctx.db.bookings.findByTrip(e.tripId());
        for (Booking b : list) {
            boolean relevant = explicit instanceof List<?> codes
                    ? codes.contains(b.getBookingCode())
                    : b.getStatus() == BookingStatus.CONFIRMED || b.getStatus() == BookingStatus.CHECKED_IN
                      || (b.getStatus() == BookingStatus.PENDING_PAYMENT && b.isAgencyBooking());
            if (relevant) send(b, text.apply(b));
        }
    }

    public void send(Booking b, String body) {
        if (b.getCustomerId() != null) {
            ctx.db.customers.find(b.getCustomerId()).ifPresent(c -> {
                NotificationChannel ch = c.getPreferredChannel();
                String addr = switch (ch) { case EMAIL -> c.getEmail(); case SMS -> c.getMobilePhone(); case IN_APP -> c.getCustomerId(); };
                deliver(c.getCustomerId(), null, addr, ch, b.getTripId(), b.getBookingCode(), body);
                // Η Θυρίδα Μηνυμάτων δείχνει πάντα το ιστορικό (FR-NOTIF-06), ανεξάρτητα από το κανάλι
            });
        } else if (b.getAgencyCode() != null) {
            ctx.db.agencies.find(b.getAgencyCode()).ifPresent(a ->
                    deliver(null, a.getAgencyCode(), a.getEmail(), NotificationChannel.EMAIL, b.getTripId(), b.getBookingCode(), body));
        }
    }

    public void notifyAdmins(String body) {
        for (StaffUser u : ctx.db.staff.findWhere(s -> s.role() == Role.ADMIN))
            deliver(null, null, u.email(), NotificationChannel.IN_APP, null, null, "[Διαχειριστής] " + body);
    }

    private void deliver(String customerId, String agencyCode, String addr, NotificationChannel ch, String tripId, String bookingCode, String body) {
        boolean ok = ctx.messaging.send(addr, ch, body);
        ctx.db.notifications.save(new NotificationRecord(ctx.newId("N"), ctx.now(), customerId, agencyCode, addr, ch, tripId, bookingCode,
                ok ? body : body + " [αποτυχία αποστολής]"));
    }

    private String tripLine(Booking b) {
        return ctx.db.trips.find(b.getTripId()).map(t -> t.getFromPort() + "→" + t.getToPort() + " " + F.format(t.getDepartureDateTime())).orElse(b.getTripId());
    }
    private static String nz(String s) { return s == null ? "" : s; }
}
