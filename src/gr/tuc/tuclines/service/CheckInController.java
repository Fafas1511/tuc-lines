package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;

/** Ψηφιακό check-in επιβατών και οχημάτων από τον Υπάλληλο Λιμένα (UC-13, FR-CHK-01/02, FR-BK-19). */
public class CheckInController {
    public record Lookup(Booking booking, Trip trip) { }
    private final ServiceContext ctx;
    public CheckInController(ServiceContext ctx) { this.ctx = ctx; }

    /** Αναζήτηση με κωδικό κράτησης ή αριθμό e-ticket (σάρωση). */
    public Lookup find(String codeOrTicket) {
        String q = codeOrTicket == null ? "" : codeOrTicket.trim().toUpperCase();
        return ctx.db.read(() -> {
            Booking b = ctx.db.bookings.find(q).or(() -> ctx.db.bookings.findByTicketNumber(q))
                    .orElseThrow(() -> new BusinessException("Δεν βρέθηκε κράτηση ή εισιτήριο " + q));
            return new Lookup(b, ctx.db.trips.find(b.getTripId()).orElseThrow());
        });
    }

    public void checkInPassenger(String bookingCode, String ticketNumber, boolean identityVerified, boolean discountDocVerified) {
        ctx.db.tx(() -> {
            Booking b = ctx.db.bookings.find(bookingCode).orElseThrow();
            Trip trip = ctx.db.trips.find(b.getTripId()).orElseThrow();
            ensureWindow(b, trip);
            PassengerTicket p = b.getPassengerTickets().stream().filter(t -> t.getTicketNumber().equals(ticketNumber)).findFirst().orElseThrow();
            if (!p.isActive()) throw new BusinessException("Το εισιτήριο έχει ακυρωθεί");
            if (p.isCheckedIn()) throw new BusinessException("Ο επιβάτης έχει ήδη κάνει check-in");
            if (!identityVerified) throw new BusinessException("Απαιτείται επιβεβαίωση ταυτοπροσωπίας");
            if (p.getDiscountType().needsDocument && !discountDocVerified)
                throw new BusinessException("Το δικαιολογητικό έκπτωσης («" + p.getDiscountType().label + "», αρ. " + p.getDiscountDocNumber()
                        + ") δεν επαληθεύτηκε – ο επιβάτης πρέπει να εκδώσει εισιτήριο χωρίς έκπτωση");
            p.setCheckedIn(true);
            finish(b);
        });
    }

    public void checkInVehicle(String bookingCode, String ticketNumber, String plateSeen, boolean categoryMatches) {
        ctx.db.tx(() -> {
            Booking b = ctx.db.bookings.find(bookingCode).orElseThrow();
            Trip trip = ctx.db.trips.find(b.getTripId()).orElseThrow();
            ensureWindow(b, trip);
            VehicleTicket v = b.getVehicleTickets().stream().filter(t -> t.getTicketNumber().equals(ticketNumber)).findFirst().orElseThrow();
            if (!v.isActive()) throw new BusinessException("Το εισιτήριο έχει ακυρωθεί");
            if (v.isCheckedIn()) throw new BusinessException("Το όχημα έχει ήδη κάνει check-in");
            if (plateSeen == null || !normalize(plateSeen).equals(normalize(v.getLicensePlate())))
                throw new BusinessException("Η πινακίδα δεν ταιριάζει με το εισιτήριο (" + v.getLicensePlate() + ")");
            if (!categoryMatches) throw new BusinessException("Η κατηγορία του οχήματος δεν αντιστοιχεί στο εισιτήριο");
            PassengerTicket driver = v.getDriverIndex() == null ? null : b.getPassengerTickets().get(v.getDriverIndex());
            if (driver != null && !driver.isCheckedIn()) throw new BusinessException("Πρώτα check-in του οδηγού " + driver.getFullName());
            v.setCheckedIn(true);
            finish(b);
        });
    }

    private void finish(Booking b) {
        if (b.allTickets().stream().filter(Ticket::isActive).allMatch(Ticket::isCheckedIn) && b.getStatus() == BookingStatus.CONFIRMED) {
            b.checkIn();
            ctx.publish(DomainEvent.of(DomainEvent.Type.BOOKING_CHECKED_IN, b.getTripId(), b.getBookingCode(), null));
        }
        ctx.db.bookings.save(b);
    }

    /**
     * Check-in: όσο το δρομολόγιο είναι CHECK_IN_OPEN/DELAYED. Μετά το κλείσιμο (30') μόνο για κρατήσεις που έγιναν
     * μετά το κλείσιμο, έως 15' πριν (check-in στον καταπέλτη – FR-BK-19).
     */
    private void ensureWindow(Booking b, Trip trip) {
        if (b.getStatus() != BookingStatus.CONFIRMED && b.getStatus() != BookingStatus.CHECKED_IN)
            throw new BusinessException("Η κράτηση είναι σε κατάσταση " + b.getStatus() + " – δεν επιτρέπεται check-in");
        if (trip.canCheckIn()) return;
        if (trip.getStatus() == TripStatus.CHECK_IN_CLOSED) {
            var close = trip.effectiveDeparture().minusMinutes(ctx.cfg().getCheckInClosesMinutes());
            var late = trip.effectiveDeparture().minusMinutes(ctx.cfg().getSalesCloseMinutes());
            if (b.getConfirmedAt() != null && !b.getConfirmedAt().isBefore(close) && ctx.now().isBefore(late)) return;
            throw new BusinessException("Το check-in έκλεισε 30' πριν τον απόπλου");
        }
        throw new BusinessException("Το check-in δεν είναι ανοιχτό (κατάσταση δρομολογίου: " + trip.getStatus() + ")");
    }
    private static String normalize(String p) { return p.replaceAll("[\\s-]", "").toUpperCase(); }
}
