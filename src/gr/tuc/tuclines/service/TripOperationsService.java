package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Χρονικά γεγονότα δρομολογίων και κρατήσεων (UC-22, UC-24, UC-25): άνοιγμα/κλείσιμο check-in, αναχωρήσεις,
 * no-show, ολοκληρώσεις, λήξη δεσμεύσεων, καθυστερήσεις και ακυρώσεις. Καλείται από τον χρονοπρογραμματιστή
 * σε κάθε βήμα, μέσα σε συναλλαγή.
 */
public class TripOperationsService {
    private final ServiceContext ctx;
    private final InventoryService inventory;
    private final CancellationController cancellations;

    public TripOperationsService(ServiceContext ctx, InventoryService inventory, CancellationController cancellations) {
        this.ctx = ctx; this.inventory = inventory; this.cancellations = cancellations;
    }

    /** UC-22: λήξη προσωρινών δεσμεύσεων και κανόνας κατάχρησης (BR-11). Επιστρέφει πλήθος. */
    public int expireHolds(LocalDateTime now) {
        int n = 0;
        // Όσο εκκρεμεί πληρωμή IRIS οι θέσεις μένουν δεσμευμένες, έως IRIS_MAX_WAIT_MINUTES από την έναρξή της
        List<Booking> due = ctx.db.bookings.findWhere(b -> b.getStatus() == BookingStatus.PENDING_PAYMENT
                && b.getExpiresAt() != null && !now.isBefore(b.getExpiresAt())
                && (b.getPendingPaymentId() == null || !now.isBefore(b.getPendingPaymentSince().plusMinutes(PaymentController.IRIS_MAX_WAIT_MINUTES)))).stream()
                .sorted(Comparator.comparing(Booking::getExpiresAt).thenComparing(Booking::getBookingCode)).toList();
        for (Booking b : due) {
            Trip t = ctx.db.trips.find(b.getTripId()).orElseThrow();
            inventory.releaseAll(t, b);
            b.expire();
            ctx.db.trips.save(t);
            ctx.db.bookings.save(b);
            n++;
            if (b.getCustomerId() != null) {
                Customer c = ctx.db.customers.find(b.getCustomerId()).orElse(null);
                if (c != null) {
                    c.getExpiredBookingTimes().add(b.getExpiresAt());
                    c.getExpiredBookingTimes().removeIf(x -> x.isBefore(now.minusHours(24)));
                    if (c.getExpiredBookingTimes().size() > ctx.cfg().getMaxExpiredHoldsPer24h() && !c.isBlockedOn(now.toLocalDate())) {
                        c.setBlockedUntilDate(now.toLocalDate());
                        ctx.publish(DomainEvent.of(DomainEvent.Type.ADMIN_ALERT, null, null, "Ο πελάτης " + c.getEmail() + " είχε "
                                + c.getExpiredBookingTimes().size() + " ληγμένες δεσμεύσεις σε 24ω και αποκλείστηκε για την υπόλοιπη ημέρα (BR-11)."));
                    }
                    ctx.db.customers.save(c);
                }
                ctx.publish(DomainEvent.of(DomainEvent.Type.BOOKING_EXPIRED, b.getTripId(), b.getBookingCode(), null));
            }
        }
        return n;
    }

    /** UC-24: μεταβάσεις κατάστασης βάσει χρόνου (BR-10). Επιστρέφει περιγραφές για το log. */
    public List<String> advanceLifecycle(LocalDateTime now) {
        List<String> log = new java.util.ArrayList<>();
        LocalDateTime horizon = now.plusHours(ctx.cfg().getCheckInOpensHours() + 1);
        List<Trip> trips = ctx.db.trips.findWhere(t -> t.getStatus() != TripStatus.COMPLETED && t.getStatus() != TripStatus.CANCELLED
                && t.getDepartureDateTime().isBefore(horizon.plusHours(ctx.cfg().getMaxDelayHours() + 1)))
                .stream().sorted(Comparator.comparing(Trip::getDepartureDateTime).thenComparing(Trip::getTripId)).toList();
        for (Trip t : trips) {
            LocalDateTime dep = t.effectiveDeparture();
            TripStatus before = t.getStatus();
            if (before == TripStatus.SCHEDULED && !now.isBefore(dep.minusHours(ctx.cfg().getCheckInOpensHours())) && now.isBefore(dep)) {
                t.openCheckIn();
            }
            if ((t.getStatus() == TripStatus.CHECK_IN_OPEN || t.getStatus() == TripStatus.DELAYED) && !t.isCheckInReminderSent()
                    && !now.isBefore(dep.minusHours(ctx.cfg().getCheckInOpensHours()))) {
                t.setCheckInReminderSent(true);
                ctx.publish(DomainEvent.of(DomainEvent.Type.TRIP_CHECKIN_OPENED, t.getTripId(), null, null));   // FR-NOTIF-03
            }
            if (t.getStatus() == TripStatus.CHECK_IN_OPEN && !now.isBefore(dep.minusMinutes(ctx.cfg().getCheckInClosesMinutes()))) {
                t.closeCheckIn();
            }
            if (t.getStatus() != TripStatus.DEPARTED && t.getStatus() != TripStatus.COMPLETED && !now.isBefore(dep)) {
                t.depart();
                departBookings(t);
                ctx.publish(DomainEvent.of(DomainEvent.Type.TRIP_DEPARTED, t.getTripId(), null, null));
            }
            if (t.getStatus() == TripStatus.DEPARTED && !now.isBefore(t.effectiveArrival())) {
                t.complete();
                for (Booking b : ctx.db.bookings.findByTrip(t.getTripId()))
                    if (b.getStatus() == BookingStatus.CHECKED_IN) { b.complete(); ctx.db.bookings.save(b); }
                ctx.publish(DomainEvent.of(DomainEvent.Type.TRIP_COMPLETED, t.getTripId(), null, null));
            }
            if (t.getStatus() != before) {
                ctx.db.trips.save(t);
                log.add(t.getTripId() + ": " + before + " → " + t.getStatus());
            }
        }
        return log;
    }

    /** Στην αναχώρηση: όσοι δεν έκαναν check-in → NO_SHOW (0% επιστροφή, BR-07)· ανεξόφλητες δεσμεύσεις λήγουν. */
    private void departBookings(Trip t) {
        for (Booking b : ctx.db.bookings.findByTrip(t.getTripId())) {
            switch (b.getStatus()) {
                case PENDING_PAYMENT -> { inventory.releaseAll(t, b); b.expire(); }
                case CONFIRMED -> {
                    if (b.allTickets().stream().anyMatch(x -> x.isActive() && x.isCheckedIn())) b.checkIn();
                    else b.markNoShow();
                }
                default -> { continue; }
            }
            ctx.db.bookings.save(b);
        }
    }

    /** Καθυστέρηση (καιρός): η συνολική καθυστέρηση μόνο αυξάνεται· > 90' δίνει δικαίωμα δωρεάν ακύρωσης. */
    public boolean delayTrip(Trip t, int totalMinutes, String reason) {
        if (totalMinutes <= t.getDelayMinutes()) return false;
        t.applyWeatherDelay(totalMinutes);
        ctx.db.trips.save(t);
        boolean free = totalMinutes > ctx.cfg().getFreeCancellationDelayMinutes();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("minutes", totalMinutes);
        data.put("freeCancellation", free && !t.isFreeCancellationNotified());
        if (free) t.setFreeCancellationNotified(true);
        ctx.publish(new DomainEvent(DomainEvent.Type.TRIP_DELAYED, t.getTripId(), null,
                reason + ". Νέα ώρα αναχώρησης: " + NotificationController.F.format(t.effectiveDeparture()) + " (+" + totalMinutes + "').", data));
        return true;
    }

    /** UC-25: ακύρωση δρομολογίου + αυτόματη πλήρης επιστροφή + ειδοποιήσεις. */
    public List<String> cancelTrip(Trip t, String reason) {
        t.cancelTrip(reason);
        ctx.db.trips.save(t);
        List<String> affected = cancellations.refundAllForCancelledTrip(t, reason);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bookings", affected);
        ctx.publish(new DomainEvent(DomainEvent.Type.TRIP_CANCELLED, t.getTripId(), null, reason + ".", data));
        return affected;
    }

    public List<Trip> tripsOn(LocalDate d) {
        return ctx.db.read(() -> ctx.db.trips.findWhere(t -> t.getDepartureDateTime().toLocalDate().equals(d)).stream()
                .sorted(Comparator.comparing(Trip::getDepartureDateTime)).toList());
    }
}
